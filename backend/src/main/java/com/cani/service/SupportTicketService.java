package com.cani.service;

import com.cani.dto.support.*;
import com.cani.entity.AuditLog;
import com.cani.entity.Notification;
import com.cani.entity.SupportTicket;
import com.cani.entity.SupportTicketMessage;
import com.cani.entity.User;
import com.cani.entity.enums.*;
import com.cani.exception.BadRequestException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.NotificationRepository;
import com.cani.repository.SupportTicketMessageRepository;
import com.cani.repository.SupportTicketRepository;
import com.cani.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Xử lý nghiệp vụ Support Tickets (SRS FE-12, UC-105 / UC-106 · SCR-25 / SCR-26).
 * Quy tắc SLA (BR-58):
 * - HIGH (BILLING, ACCOUNT): phản hồi 4h
 * - MEDIUM (TECHNICAL, GENERAL): phản hồi 1 ngày
 * - LOW (OTHER): phản hồi 3 ngày
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class SupportTicketService {

    private final SupportTicketRepository supportTicketRepository;
    private final SupportTicketMessageRepository supportTicketMessageRepository;
    private final UserRepository userRepository;
    private final NotificationRepository notificationRepository;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.cani.repository.SupportConversationRepository supportConversationRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.cani.repository.SupportMessageRepository supportMessageRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SupabaseStorageService supabaseStorageService;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    // ------------------------------------------------------------------
    // UC-105: Nộp ticket hỗ trợ
    // ------------------------------------------------------------------

    @Transactional
    public SupportTicketResponseDto createTicket(UUID userId, CreateTicketRequestDto req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", userId));

        TicketPriority priority = mapCategoryToPriority(req.getCategory());
        Instant slaDeadline = calculateSlaDeadline(priority);
        String referenceNo = generateReferenceNo();

        String attachmentsJson = null;
        if (req.getAttachments() != null && !req.getAttachments().isEmpty()) {
            try {
                attachmentsJson = objectMapper.writeValueAsString(req.getAttachments());
            } catch (JsonProcessingException e) {
                log.warn("Không thể serialize attachments ticket: {}", e.getMessage());
            }
        }

        SupportTicket ticket = SupportTicket.builder()
                .referenceNo(referenceNo)
                .userId(userId)
                .category(req.getCategory())
                .priority(priority)
                .subject(req.getSubject())
                .description(req.getDescription())
                .attachments(attachmentsJson)
                .status(TicketStatus.OPEN)
                .slaDeadline(slaDeadline)
                .build();

        ticket = supportTicketRepository.save(ticket);

        // Tạo tin nhắn mở đầu thread từ mô tả của user
        SupportTicketMessage initialMsg = SupportTicketMessage.builder()
                .ticketId(ticket.getId())
                .senderId(userId)
                .body(req.getDescription())
                .isInternal(false)
                .build();
        supportTicketMessageRepository.save(initialMsg);

        // Thông báo đội Customer Care
        notifyCcTeam(ticket);

        // Ghi Audit log (BR-70)
        recordAudit(userId, "SUBMIT_TICKET", ticket, null, Map.of(
                "referenceNo", ticket.getReferenceNo(),
                "category", ticket.getCategory().name(),
                "priority", ticket.getPriority().name()
        ));

        return toResponseDto(ticket, false);
    }

    // ------------------------------------------------------------------
    // UC-106: Danh sách ticket của tôi
    // ------------------------------------------------------------------

    public List<SupportTicketResponseDto> getMyTickets(UUID userId) {
        if (!userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("Người dùng", "id", userId);
        }
        return supportTicketRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(ticket -> toResponseDto(ticket, false))
                .toList();
    }

    // ------------------------------------------------------------------
    // UC-106 / SCR-26: Xem chi tiết ticket
    // ------------------------------------------------------------------

    public SupportTicketResponseDto getTicketDetail(UUID ticketId, UUID requesterId) {
        SupportTicket ticket = getTicketOrThrow(ticketId);
        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", requesterId));

        boolean isOwner = ticket.getUserId().equals(requesterId);
        boolean isStaff = isStaff(requester);

        if (!isOwner && !isStaff) {
            throw new BadRequestException("Bạn không có quyền xem phiếu hỗ trợ này");
        }

        return toResponseDto(ticket, isStaff);
    }

    // ------------------------------------------------------------------
    // UC-106 / SCR-26: Phản hồi ticket (Reply & Internal Note)
    // ------------------------------------------------------------------

    @Transactional
    public SupportTicketResponseDto reply(UUID ticketId, UUID requesterId, ReplyTicketRequestDto req) {
        SupportTicket ticket = getTicketOrThrow(ticketId);

        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new BadRequestException("Phiếu hỗ trợ đã đóng, không thể phản hồi");
        }

        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", requesterId));

        boolean isOwner = ticket.getUserId().equals(requesterId);
        boolean isStaff = isStaff(requester);

        if (!isOwner && !isStaff) {
            throw new BadRequestException("Bạn không có quyền phản hồi phiếu hỗ trợ này");
        }

        boolean isInternal = Boolean.TRUE.equals(req.getIsInternal());
        if (isInternal && !isStaff) {
            throw new BadRequestException("Người dùng thường không được tạo ghi chú nội bộ");
        }

        String bodyContent = req.getEffectiveBody();
        if (bodyContent.length() < 5 || bodyContent.length() > 3000) {
            throw new BadRequestException("Nội dung phản hồi phải từ 5 đến 3000 ký tự");
        }

        SupportTicketMessage msg = SupportTicketMessage.builder()
                .ticketId(ticket.getId())
                .senderId(requesterId)
                .body(bodyContent)
                .isInternal(isInternal)
                .attachmentUrl(req.getAttachmentUrl())
                .build();
        supportTicketMessageRepository.save(msg);

        if (isStaff && ticket.getStatus() == TicketStatus.OPEN && !isInternal) {
            ticket.setStatus(TicketStatus.IN_PROGRESS);
            if (ticket.getAssignedTo() == null) {
                ticket.setAssignedTo(requesterId);
            }
            ticket = supportTicketRepository.save(ticket);
        }

        // Thông báo phía đối diện
        if (isStaff) {
            if (!isInternal) {
                notifyUser(ticket.getUserId(), "Có phản hồi mới cho phiếu hỗ trợ " + ticket.getReferenceNo(),
                        "Bộ phận Chăm sóc khách hàng đã phản hồi: " + previewText(bodyContent), ticket);
            }
        } else {
            if (ticket.getAssignedTo() != null) {
                notifyUser(ticket.getAssignedTo(), "Người dùng đã phản hồi phiếu hỗ trợ " + ticket.getReferenceNo(),
                        "Nội dung phản hồi: " + previewText(bodyContent), ticket);
            } else {
                notifyCcTeam(ticket);
            }
        }

        // Ghi Audit log (BR-70)
        recordAudit(requesterId, "REPLY_TICKET", ticket, null, Map.of(
                "isInternal", String.valueOf(isInternal)
        ));

        return toResponseDto(ticket, isStaff);
    }

    // ------------------------------------------------------------------
    // UC-106: Người dùng đánh dấu đã giải quyết (Mark Resolved)
    // ------------------------------------------------------------------

    @Transactional
    public SupportTicketResponseDto markResolved(UUID ticketId, UUID userId) {
        SupportTicket ticket = getTicketOrThrow(ticketId);

        if (!ticket.getUserId().equals(userId)) {
            throw new BadRequestException("Chỉ người gửi phiếu hỗ trợ mới được đánh dấu đã giải quyết");
        }

        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new BadRequestException("Phiếu hỗ trợ đã được đóng trước đó");
        }

        TicketStatus oldStatus = ticket.getStatus();
        ticket.setStatus(TicketStatus.CLOSED);
        ticket.setResolvedBy(userId);
        ticket.setClosedAt(Instant.now());
        ticket = supportTicketRepository.save(ticket);

        supportTicketMessageRepository.save(SupportTicketMessage.builder()
                .ticketId(ticket.getId())
                .senderId(userId)
                .body("Người dùng đã xác nhận giải quyết vấn đề và đóng phiếu hỗ trợ.")
                .isInternal(false)
                .build());

        if (ticket.getAssignedTo() != null) {
            notifyUser(ticket.getAssignedTo(), "Phiếu hỗ trợ " + ticket.getReferenceNo() + " đã được người dùng đóng",
                    "Người dùng đã xác nhận vấn đề được giải quyết.", ticket);
        }

        recordAudit(userId, "CLOSE_TICKET", ticket,
                Map.of("status", oldStatus.name()),
                Map.of("status", TicketStatus.CLOSED.name(), "resolvedBy", userId.toString()));

        if (ticket.getConversationId() != null && supportConversationRepository != null) {
            Optional<com.cani.entity.SupportConversation> convOpt = supportConversationRepository.findById(ticket.getConversationId());
            if (convOpt.isPresent()) {
                com.cani.entity.SupportConversation conv = convOpt.get();
                if (ticket.getId().equals(conv.getActiveTicketId())) {
                    conv.setActiveTicketId(null);
                    supportConversationRepository.save(conv);
                }
            }
        }

        return toResponseDto(ticket, false);
    }

    // ------------------------------------------------------------------
    // SCR-26: Customer Care / Admin đóng ticket kèm lý do
    // ------------------------------------------------------------------

    @Transactional
    public SupportTicketResponseDto closeTicket(UUID ticketId, UUID ccId, CloseTicketRequestDto req) {
        // Kiểm tra quyền nhân sự CSKH/Admin và trạng thái phiếu chưa bị đóng
        SupportTicket ticket = getTicketOrThrow(ticketId);
        User cc = userRepository.findById(ccId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", ccId));

        if (!isStaff(cc)) {
            throw new BadRequestException("Chỉ Bộ phận Chăm sóc khách hàng hoặc Quản trị viên mới có quyền đóng phiếu hỗ trợ");
        }

        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new BadRequestException("Phiếu hỗ trợ đã được đóng trước đó");
        }

        // Chuyển trạng thái phiếu sang CLOSED, lưu thông tin người đóng và ghi tin nhắn lý do đóng
        TicketStatus oldStatus = ticket.getStatus();
        ticket.setStatus(TicketStatus.CLOSED);
        ticket.setResolvedBy(ccId);
        ticket.setClosedAt(Instant.now());
        ticket = supportTicketRepository.save(ticket);

        supportTicketMessageRepository.save(SupportTicketMessage.builder()
                .ticketId(ticket.getId())
                .senderId(ccId)
                .body("Đóng phiếu hỗ trợ: " + req.getRationale())
                .isInternal(false)
                .build());

        // Gửi thông báo cho người tạo phiếu và ghi AuditLog
        notifyUser(ticket.getUserId(), "Phiếu hỗ trợ " + ticket.getReferenceNo() + " đã được đóng",
                "Lý do: " + req.getRationale(), ticket);

        recordAudit(ccId, "CLOSE_TICKET", ticket,
                Map.of("status", oldStatus.name()),
                Map.of("status", TicketStatus.CLOSED.name(), "rationale", req.getRationale()));

        // Tự động gỡ active_ticket_id và bắn thông báo vào Live Chat nếu có liên kết
        if (ticket.getConversationId() != null && supportConversationRepository != null) {
            Optional<com.cani.entity.SupportConversation> convOpt = supportConversationRepository.findById(ticket.getConversationId());
            if (convOpt.isPresent()) {
                com.cani.entity.SupportConversation conv = convOpt.get();
                if (ticket.getId().equals(conv.getActiveTicketId())) {
                    conv.setActiveTicketId(null);
                    supportConversationRepository.save(conv);
                }
                if (supportMessageRepository != null) {
                    supportMessageRepository.save(com.cani.entity.SupportMessage.builder()
                            .conversationId(conv.getId())
                            .senderId(ccId)
                            .senderRole("CUSTOMER_CARE")
                            .senderName("Hệ thống CANi Support")
                            .messageText("✅ Phiếu hỗ trợ #" + ticket.getReferenceNo() + " đã được xử lý hoàn tất và đóng. Lý do: " + req.getRationale())
                            .isRead(false)
                            .build());
                }
            }
        }

        return toResponseDto(ticket, true);
    }

    // ------------------------------------------------------------------
    // OMNICHANNEL: Leo thang phiên Live Chat thành Ticket SLA (Escalate to Ticket)
    // ------------------------------------------------------------------
    @Transactional
    public SupportTicketResponseDto escalateChatToTicket(UUID conversationId, EscalateChatToTicketRequestDto req, UUID staffId) {
        if (supportConversationRepository == null) {
            throw new BadRequestException("Hệ thống hội thoại hiện chưa sẵn sàng.");
        }
        com.cani.entity.SupportConversation conv = supportConversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Hội thoại", "id", conversationId));

        if (conv.getActiveTicketId() != null) {
            Optional<SupportTicket> existingTicketOpt = supportTicketRepository.findById(conv.getActiveTicketId());
            if (existingTicketOpt.isPresent() && existingTicketOpt.get().getStatus() != TicketStatus.CLOSED) {
                throw new BadRequestException("Phiên trò chuyện này đã có phiếu hỗ trợ đang xử lý (#" + existingTicketOpt.get().getReferenceNo() + ")");
            }
        }

        TicketPriority priority = req.getPriority() != null ? req.getPriority() : mapCategoryToPriority(req.getCategory());
        Instant slaDeadline = calculateSlaDeadline(priority);
        String referenceNo = generateReferenceNo();

        // Lấy tóm tắt tin nhắn gần nhất nếu không có customDescription
        String description = req.getCustomDescription();
        if (description == null || description.isBlank()) {
            if (supportMessageRepository != null) {
                List<com.cani.entity.SupportMessage> recentMsgs = supportMessageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId);
                if (!recentMsgs.isEmpty()) {
                    int startIdx = Math.max(0, recentMsgs.size() - 8);
                    StringBuilder sb = new StringBuilder("--- Ngữ cảnh trích xuất từ phiên Trò chuyện trực tuyến ---\n");
                    for (int i = startIdx; i < recentMsgs.size(); i++) {
                        com.cani.entity.SupportMessage m = recentMsgs.get(i);
                        sb.append("[").append(m.getSenderRole()).append("] ")
                                .append(m.getSenderName() != null ? m.getSenderName() : "Người dùng")
                                .append(": ").append(m.getMessageText()).append("\n");
                    }
                    description = sb.toString();
                } else {
                    description = "Chuyển đổi từ phiên Trò chuyện trực tuyến.";
                }
            } else {
                description = "Chuyển đổi từ phiên Trò chuyện trực tuyến.";
            }
        }

        boolean escalateToAdmin = "ADMIN".equalsIgnoreCase(req.getTargetQueue());
        UUID assignedTarget = req.getTargetAssigneeId();
        if (assignedTarget == null) {
            if (escalateToAdmin) {
                List<User> admins = userRepository.findByRole(UserRole.ADMIN);
                if (!admins.isEmpty()) {
                    assignedTarget = admins.get(0).getUserId();
                }
            } else {
                assignedTarget = staffId;
            }
        }

        SupportTicket ticket = SupportTicket.builder()
                .referenceNo(referenceNo)
                .userId(conv.getUserId())
                .conversationId(conversationId)
                .category(req.getCategory())
                .priority(priority)
                .subject(req.getSubject())
                .description(description)
                .status(assignedTarget != null ? TicketStatus.IN_PROGRESS : TicketStatus.OPEN)
                .assignedTo(assignedTarget)
                .slaDeadline(slaDeadline)
                .build();

        ticket = supportTicketRepository.save(ticket);

        // Tạo tin nhắn mở đầu thread
        String queueLabel = escalateToAdmin ? "Hàng đợi Quản trị viên (Admin Queue)" : "Hàng đợi Chăm sóc khách hàng";
        supportTicketMessageRepository.save(SupportTicketMessage.builder()
                .ticketId(ticket.getId())
                .senderId(staffId)
                .body("Đã chuyển cấp hội thoại sang " + queueLabel + " — Phiếu hỗ trợ #" + referenceNo + ".\n" + description)
                .isInternal(false)
                .build());

        // Cập nhật active_ticket_id & trạng thái ESCALATED cho conversation
        conv.setActiveTicketId(ticket.getId());
        conv.setStatus(escalateToAdmin ? "ESCALATED" : "ACTIVE");
        supportConversationRepository.save(conv);

        if (escalateToAdmin) {
            final SupportTicket savedTicket = ticket;
            userRepository.findByRole(UserRole.ADMIN).forEach(admin ->
                    saveNotification(admin, "Hội thoại hỗ trợ được chuyển cấp lên Admin",
                            "Phiếu hỗ trợ #" + referenceNo + " cần Quản trị viên thẩm định: " + req.getSubject(),
                            savedTicket));
        }

        // Bắn tin nhắn bot vào Live Chat để thông báo cho User
        if (supportMessageRepository != null) {
            supportMessageRepository.save(com.cani.entity.SupportMessage.builder()
                    .conversationId(conversationId)
                    .senderId(staffId)
                    .senderRole("CUSTOMER_CARE")
                    .senderName("Hệ thống CANi Support")
                    .messageText("Yêu cầu hỗ trợ của bạn đã được chuyển thành Phiếu hỗ trợ #" + referenceNo
                            + " (" + queueLabel + " · Mức độ: " + priority + ").")
                    .isRead(false)
                    .build());
        }

        // Ghi Audit log
        recordAudit(staffId, "ESCALATE_CHAT_TO_TICKET", ticket, null, Map.of(
                "conversationId", conversationId.toString(),
                "referenceNo", referenceNo,
                "targetQueue", escalateToAdmin ? "ADMIN" : "CUSTOMER_CARE"
        ));

        return toResponseDto(ticket, true);
    }

    // ------------------------------------------------------------------
    // SCR-25 / SCR-26: Phân công hoặc nhận ticket
    // ------------------------------------------------------------------

    @Transactional
    public SupportTicketResponseDto assignTicket(UUID ticketId, UUID actorId, AssignTicketRequestDto req) {
        // Kiểm tra quyền nhân sự CSKH/Admin và xác định người nhận phân công
        SupportTicket ticket = getTicketOrThrow(ticketId);
        User actor = userRepository.findById(actorId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", actorId));

        if (!isStaff(actor)) {
            throw new BadRequestException("Chỉ Bộ phận Chăm sóc khách hàng hoặc Quản trị viên mới có quyền phân công phiếu hỗ trợ");
        }

        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new BadRequestException("Không thể phân công phiếu hỗ trợ đã đóng");
        }

        UUID targetCcUserId = (req != null && req.getTargetCcUserId() != null)
                ? req.getTargetCcUserId()
                : actorId;

        User targetCc = userRepository.findById(targetCcUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Người dùng", "id", targetCcUserId));

        if (!isStaff(targetCc)) {
            throw new BadRequestException("Người nhận phân công phải thuộc Bộ phận Chăm sóc khách hàng hoặc Quản trị viên");
        }

        // Gán người phụ trách, chuyển trạng thái OPEN -> IN_PROGRESS và gửi thông báo + AuditLog
        UUID oldAssigned = ticket.getAssignedTo();
        ticket.setAssignedTo(targetCcUserId);
        if (ticket.getStatus() == TicketStatus.OPEN) {
            ticket.setStatus(TicketStatus.IN_PROGRESS);
        }
        ticket = supportTicketRepository.save(ticket);

        notifyUser(targetCcUserId, "Bạn được phân công xử lý phiếu hỗ trợ " + ticket.getReferenceNo(),
                "Vui lòng kiểm tra và xử lý phiếu hỗ trợ đúng thời hạn quy định.", ticket);

        recordAudit(actorId, "ASSIGN_TICKET", ticket,
                Map.of("assignedTo", oldAssigned != null ? oldAssigned.toString() : "null"),
                Map.of("assignedTo", targetCcUserId.toString(), "status", ticket.getStatus().name()));

        return toResponseDto(ticket, true);
    }

    // ------------------------------------------------------------------
    // SCR-25: Hàng đợi ticket cho Customer Care
    // ------------------------------------------------------------------

    public List<SupportTicketQueueItemDto> getQueue() {
        List<SupportTicket> activeTickets = supportTicketRepository.findByStatusInOrderBySlaDeadlineAsc(
                List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS)
        );
        return toQueueItems(activeTickets);
    }

    /**
     * SCR-25 (phân tầng CC): Hàng đợi chỉ gồm các phiếu đang được giao cho CC này.
     */
    public List<SupportTicketQueueItemDto> getQueueForCc(UUID ccUserId) {
        List<SupportTicket> activeTickets = supportTicketRepository.findByStatusInAndAssignedTo(
                List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS), ccUserId
        );
        return toQueueItems(activeTickets);
    }

    /**
     * SCR-25 / SCR-26: Danh sách nhân sự Customer Care & Admin kèm số lượng phiếu đang xử lý để phân công / chuyển cấp.
     */
    public List<CustomerCareStaffDto> getCustomerCareStaff() {
        List<User> staffList = new ArrayList<>(userRepository.findByRole(UserRole.CUSTOMER_CARE));
        staffList.addAll(userRepository.findByRole(UserRole.ADMIN));
        return staffList.stream()
                .map(cc -> CustomerCareStaffDto.builder()
                        .userId(cc.getUserId())
                        .fullName(cc.getFullName())
                        .email(cc.getEmail())
                        .role(cc.getRole() != null ? cc.getRole().name() : "CUSTOMER_CARE")
                        .assignedCount(supportTicketRepository.countByStatusInAndAssignedTo(
                                List.of(TicketStatus.OPEN, TicketStatus.IN_PROGRESS), cc.getUserId()
                        ))
                        .build())
                .toList();
    }

    private List<SupportTicketQueueItemDto> toQueueItems(List<SupportTicket> activeTickets) {
        Instant now = Instant.now();

        Set<UUID> allUserIds = activeTickets.stream()
                .flatMap(t -> java.util.stream.Stream.of(t.getUserId(), t.getAssignedTo()))
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        Map<UUID, User> userMap = userRepository.findAllById(allUserIds).stream()
                .collect(java.util.stream.Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));

        return activeTickets.stream()
                .map(ticket -> {
                    // TODO (Optimization): N+1 query chấp nhận được ở quy mô MVP (queue limit 50). Khi scale lớn,
                    // chuyển sang @Query với MAX(created_at) GROUP BY ticket_id để nạp toàn bộ lastMessageAt trong 1 truy vấn.
                    Instant lastMessageAt = supportTicketMessageRepository
                            .findFirstByTicketIdOrderByCreatedAtDesc(ticket.getId())
                            .map(SupportTicketMessage::getCreatedAt)
                            .orElse(ticket.getCreatedAt());

                    boolean slaAtRisk = isSlaAtRisk(ticket, now);
                    User customer = ticket.getUserId() != null ? userMap.get(ticket.getUserId()) : null;
                    User staff = ticket.getAssignedTo() != null ? userMap.get(ticket.getAssignedTo()) : null;
                    String assignedName = staff != null ? staff.getFullName() : null;
                    String assignedRole = staff != null ? (staff.getRole() != null && staff.getRole().name().equals("CUSTOMER_CARE") ? "CSKH" : (staff.getRole() != null ? staff.getRole().name() : "CSKH")) : null;

                    return SupportTicketQueueItemDto.builder()
                            .id(ticket.getId())
                            .referenceNo(ticket.getReferenceNo())
                            .conversationId(ticket.getConversationId())
                            .category(ticket.getCategory())
                            .priority(ticket.getPriority())
                            .subject(ticket.getSubject())
                            .status(ticket.getStatus())
                            .userId(ticket.getUserId())
                            .userName(customer != null ? customer.getFullName() : null)
                            .userPhone(customer != null ? customer.getPhone() : null)
                            .userEmail(customer != null ? customer.getEmail() : null)
                            .userAvatar(customer != null ? customer.getAvatarUrl() : null)
                            .assignedTo(ticket.getAssignedTo())
                            .assignedName(assignedName)
                            .assignedRole(assignedRole)
                            .slaDeadline(ticket.getSlaDeadline())
                            .lastMessageAt(lastMessageAt)
                            .slaAtRisk(slaAtRisk)
                            .createdAt(ticket.getCreatedAt())
                            .build();
                })
                .sorted((a, b) -> {
                    // 1) slaAtRisk trước
                    int riskCompare = Boolean.compare(b.getSlaAtRisk(), a.getSlaAtRisk());
                    if (riskCompare != 0) {
                        return riskCompare;
                    }
                    // 2) Cũ nhất trước theo createdAt
                    if (a.getCreatedAt() != null && b.getCreatedAt() != null) {
                        return a.getCreatedAt().compareTo(b.getCreatedAt());
                    }
                    return 0;
                })
                .limit(50)
                .toList();
    }

    // ------------------------------------------------------------------
    // Helpers & Mappers
    // ------------------------------------------------------------------

    public TicketPriority mapCategoryToPriority(TicketCategory category) {
        if (category == null) {
            return TicketPriority.LOW;
        }
        if (category == TicketCategory.BILLING || category == TicketCategory.ACCOUNT) {
            return TicketPriority.HIGH;
        }
        if (category == TicketCategory.TECHNICAL || category == TicketCategory.GENERAL) {
            return TicketPriority.MEDIUM;
        }
        return TicketPriority.LOW;
    }

    public Instant calculateSlaDeadline(TicketPriority priority) {
        Instant now = Instant.now();
        if (priority == TicketPriority.HIGH) {
            return now.plus(4, ChronoUnit.HOURS);
        }
        if (priority == TicketPriority.MEDIUM) {
            return now.plus(1, ChronoUnit.DAYS);
        }
        return now.plus(3, ChronoUnit.DAYS);
    }

    /**
     * Đánh dấu phiếu sắp đến hạn hoặc đã quá hạn theo ngưỡng phù hợp từng mức ưu tiên.
     */
    private boolean isSlaAtRisk(SupportTicket ticket, Instant now) {
        if (ticket.getStatus() == TicketStatus.CLOSED || ticket.getSlaDeadline() == null) {
            return false;
        }
        TicketPriority priority = ticket.getPriority();
        Instant threshold;
        if (priority == TicketPriority.HIGH) {
            threshold = now.plus(1, ChronoUnit.HOURS);
        } else if (priority == TicketPriority.MEDIUM) {
            threshold = now.plus(6, ChronoUnit.HOURS);
        } else {
            threshold = now.plus(24, ChronoUnit.HOURS);
        }
        return ticket.getSlaDeadline().isBefore(threshold);
    }

    private String generateReferenceNo() {
        String dateStr = DATE_FORMATTER.format(Instant.now());
        String randomSuffix = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        return "TKT-" + dateStr + "-" + randomSuffix;
    }

    private boolean isStaff(User user) {
        return user != null && (user.getRole() == UserRole.CUSTOMER_CARE || user.getRole() == UserRole.ADMIN);
    }

    private String previewText(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 80 ? text : text.substring(0, 77) + "...";
    }

    private SupportTicket getTicketOrThrow(UUID ticketId) {
        return supportTicketRepository.findById(ticketId)
                .orElseThrow(() -> new ResourceNotFoundException("Phiếu hỗ trợ", "id", ticketId));
    }

    private void saveNotification(User user, String title, String body, SupportTicket ticket) {
        try {
            notificationRepository.save(Notification.builder()
                    .user(user)
                    .title(title)
                    .body(body)
                    .type(NotificationType.SUPPORT_TICKET)
                    .referenceType("SUPPORT_TICKET")
                    .referenceId(ticket.getId())
                    .build());
        } catch (Exception ex) {
            // Thông báo phụ trợ không được làm rollback giao dịch tạo/phản hồi ticket
            log.warn("Không thể lưu thông báo Support Ticket {} cho user {}: {}",
                    ticket != null ? ticket.getId() : null,
                    user != null ? user.getUserId() : null,
                    ex.getMessage());
        }
    }

    private void notifyUser(UUID userId, String title, String body, SupportTicket ticket) {
        if (userId == null) {
            return;
        }
        try {
            userRepository.findById(userId).ifPresent(u -> saveNotification(u, title, body, ticket));
        } catch (Exception ex) {
            log.warn("Không thể gửi thông báo Support Ticket tới user {}: {}", userId, ex.getMessage());
        }
    }

    private void notifyCcTeam(SupportTicket ticket) {
        try {
            userRepository.findByRole(UserRole.CUSTOMER_CARE).forEach(cc ->
                    saveNotification(cc, "Có phiếu hỗ trợ mới trong hàng đợi",
                            "Phiếu hỗ trợ " + ticket.getReferenceNo() + " (" + ticket.getCategory() + ") cần tiếp nhận.",
                            ticket));
        } catch (Exception ex) {
            log.warn("Không thể thông báo tới đội CSKH cho ticket {}: {}",
                    ticket != null ? ticket.getReferenceNo() : null, ex.getMessage());
        }
    }

    private void recordAudit(UUID actorUserId, String action, SupportTicket ticket,
                             Map<String, String> oldValues, Map<String, String> newValues) {
        try {
            AuditLog entry = AuditLog.builder()
                    .userId(actorUserId)
                    .action(action)
                    .entityType("SUPPORT_TICKET")
                    .entityId(ticket.getId())
                    .oldValues(oldValues != null ? objectMapper.writeValueAsString(oldValues) : null)
                    .newValues(newValues != null ? objectMapper.writeValueAsString(newValues) : null)
                    .build();
            auditLogService.logAction(entry);
        } catch (JsonProcessingException e) {
            log.error("Không thể chuẩn bị AuditLog cho ticket {}: {}", ticket.getId(), e.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private SupportTicketResponseDto toResponseDto(SupportTicket ticket, boolean isStaff) {
        List<String> attachmentsList = Collections.emptyList();
        if (ticket.getAttachments() != null && !ticket.getAttachments().isBlank()) {
            try {
                attachmentsList = objectMapper.readValue(ticket.getAttachments(), List.class);
            } catch (Exception e) {
                log.warn("Không thể parse attachments cho ticket {}: {}", ticket.getId(), e.getMessage());
            }
        }

        List<SupportTicketMessage> messages = supportTicketMessageRepository.findByTicketIdOrderByCreatedAtAsc(ticket.getId());

        Set<UUID> senderIds = messages.stream()
                .map(SupportTicketMessage::getSenderId)
                .filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
        Map<UUID, User> senderMap = userRepository.findAllById(senderIds).stream()
                .collect(java.util.stream.Collectors.toMap(User::getUserId, u -> u, (a, b) -> a));

        List<SupportTicketResponseDto.MessageDto> messageDtos = messages.stream()
                .filter(m -> isStaff || !Boolean.TRUE.equals(m.getIsInternal()))
                .map(m -> {
                    User sender = m.getSenderId() != null ? senderMap.get(m.getSenderId()) : null;
                    boolean staffMsg = isStaff(sender);
                    String senderRoleName = staffMsg ? "CUSTOMER_CARE" : "USER";
                    String senderDisplayName = staffMsg ? "Chuyên viên hỗ trợ" : "Người gửi";

                    return SupportTicketResponseDto.MessageDto.builder()
                            .id(m.getId())
                            .ticketId(m.getTicketId())
                            .senderId(m.getSenderId())
                            .senderName(senderDisplayName)
                            .senderRole(senderRoleName)
                            .isStaffReply(staffMsg)
                            .body(m.getBody())
                            .message(m.getBody())
                            .isInternal(m.getIsInternal())
                            .attachmentUrl(m.getAttachmentUrl())
                            .createdAt(m.getCreatedAt())
                            .build();
                })
                .toList();

        boolean slaAtRisk = isSlaAtRisk(ticket, Instant.now());

        boolean canReply = ticket.getStatus() != TicketStatus.CLOSED;
        User customer = ticket.getUserId() != null ? userRepository.findById(ticket.getUserId()).orElse(null) : null;
        User staff = ticket.getAssignedTo() != null ? userRepository.findById(ticket.getAssignedTo()).orElse(null) : null;
        String assignedName = staff != null ? staff.getFullName() : null;
        String assignedRole = staff != null ? (staff.getRole() != null && staff.getRole().name().equals("CUSTOMER_CARE") ? "CSKH" : (staff.getRole() != null ? staff.getRole().name() : "CSKH")) : null;

        return SupportTicketResponseDto.builder()
                .id(ticket.getId())
                .referenceNo(ticket.getReferenceNo())
                .conversationId(ticket.getConversationId())
                .userId(ticket.getUserId())
                .userName(customer != null ? customer.getFullName() : null)
                .userPhone(customer != null ? customer.getPhone() : null)
                .userEmail(customer != null ? customer.getEmail() : null)
                .userAvatar(customer != null ? customer.getAvatarUrl() : null)
                .category(ticket.getCategory())
                .priority(ticket.getPriority())
                .subject(ticket.getSubject())
                .description(ticket.getDescription())
                .attachments(attachmentsList)
                .status(ticket.getStatus())
                .assignedTo(ticket.getAssignedTo())
                .assignedName(assignedName)
                .assignedRole(assignedRole)
                .slaDeadline(ticket.getSlaDeadline())
                .resolvedBy(ticket.getResolvedBy())
                .closedAt(ticket.getClosedAt())
                .slaAtRisk(slaAtRisk)
                .canReply(canReply)
                .createdAt(ticket.getCreatedAt())
                .updatedAt(ticket.getUpdatedAt())
                .messages(messageDtos)
                .build();
    }

    private static final String TICKET_UPLOAD_DIR = "uploads/support-tickets";
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "webp", "gif", "pdf", "doc", "docx", "xls", "xlsx", "txt", "csv", "zip"
    );

    /**
     * Tải tệp đính kèm / hình ảnh cho ticket hỗ trợ (UC-105 / UC-106).
     * Hỗ trợ cả hình ảnh và các tệp tài liệu văn bản (PDF, DOCX, TXT, XLS...).
     */
    public String uploadAttachment(MultipartFile file) {
        return uploadAttachment(file, null);
    }

    public String uploadAttachment(MultipartFile file, UUID uploaderUserId) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Tệp tải lên không được để trống");
        }

        String originalFilename = file.getOriginalFilename();
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf(".") + 1).toLowerCase();
        }

        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BadRequestException("Chỉ chấp nhận các định dạng tệp: " + String.join(", ", ALLOWED_EXTENSIONS));
        }

        if (file.getSize() > 10 * 1024 * 1024) {
            throw new BadRequestException("Dung lượng tệp không được vượt quá 10MB");
        }

        try {
            String savedFilename = "tkt_" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
            return supabaseStorageService != null
                    ? supabaseStorageService.uploadEvidenceWithLocalFallback(
                            "support", uploaderUserId, TICKET_UPLOAD_DIR, "/api/v1/support/tickets/attachments/", savedFilename, file)
                    : SupabaseStorageService.saveLocally(
                            TICKET_UPLOAD_DIR, "/api/v1/support/tickets/attachments/", savedFilename, file);
        } catch (IOException e) {
            log.error("Lỗi khi lưu tệp đính kèm ticket: {}", e.getMessage(), e);
            throw new BadRequestException("Không thể lưu tệp đính kèm. Vui lòng thử lại.");
        }
    }

    /**
     * Tải tài nguyên tệp đính kèm đã lưu theo tên file.
     */
    public Resource loadAttachment(String filename) {
        try {
            if (filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
                throw new BadRequestException("Tên tệp không hợp lệ");
            }
            Path filePath = Paths.get(TICKET_UPLOAD_DIR).resolve(filename).normalize();
            Resource resource = new UrlResource(filePath.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            } else {
                throw new ResourceNotFoundException("Không tìm thấy tệp đính kèm: " + filename);
            }
        } catch (MalformedURLException e) {
            throw new ResourceNotFoundException("Đường dẫn tệp không hợp lệ: " + filename);
        }
    }
}

