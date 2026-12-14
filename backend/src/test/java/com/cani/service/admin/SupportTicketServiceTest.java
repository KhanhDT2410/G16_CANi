package com.cani.service.admin;

import com.cani.service.*;

import com.cani.dto.support.AssignTicketRequestDto;
import com.cani.dto.support.CloseTicketRequestDto;
import com.cani.dto.support.CreateTicketRequestDto;
import com.cani.dto.support.EscalateChatToTicketRequestDto;
import com.cani.dto.support.ReplyTicketRequestDto;
import com.cani.dto.support.SupportTicketQueueItemDto;
import com.cani.dto.support.SupportTicketResponseDto;
import com.cani.entity.AuditLog;
import com.cani.entity.Notification;
import com.cani.entity.SupportConversation;
import com.cani.entity.SupportMessage;
import com.cani.entity.SupportTicket;
import com.cani.entity.SupportTicketMessage;
import com.cani.entity.User;
import com.cani.entity.enums.TicketCategory;
import com.cani.entity.enums.TicketPriority;
import com.cani.entity.enums.TicketStatus;
import com.cani.entity.enums.UserRole;
import com.cani.exception.BadRequestException;
import com.cani.repository.NotificationRepository;
import com.cani.repository.SupportConversationRepository;
import com.cani.repository.SupportMessageRepository;
import com.cani.repository.SupportTicketMessageRepository;
import com.cani.repository.SupportTicketRepository;
import com.cani.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.core.io.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SupportTicketServiceTest {

    @Mock private SupportTicketRepository supportTicketRepository;
    @Mock private SupportTicketMessageRepository supportTicketMessageRepository;
    @Mock private UserRepository userRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private AuditLogService auditLogService;
    @Mock private SupportConversationRepository supportConversationRepository;
    @Mock private SupportMessageRepository supportMessageRepository;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private SupportTicketService supportTicketService;

    private UUID userId;
    private UUID ccId;
    private UUID strangerId;
    private User normalUser;
    private User ccUser;
    private User strangerUser;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        ccId = UUID.randomUUID();
        strangerId = UUID.randomUUID();

        normalUser = User.builder().userId(userId).role(UserRole.WORKER).build();
        ccUser = User.builder().userId(ccId).role(UserRole.CUSTOMER_CARE).build();
        strangerUser = User.builder().userId(strangerId).role(UserRole.WORKER).build();

        org.springframework.test.util.ReflectionTestUtils.setField(supportTicketService, "supportConversationRepository", supportConversationRepository);
        org.springframework.test.util.ReflectionTestUtils.setField(supportTicketService, "supportMessageRepository", supportMessageRepository);
    }

    @Test
    @DisplayName("1. Submit BILLING -> Priority HIGH, deadline ~ now + 4h, reference bắt đầu bằng TKT-")
    void testCreateTicketBilling_HighPriority() {
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> {
            SupportTicket t = invocation.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        CreateTicketRequestDto req = CreateTicketRequestDto.builder()
                .category(TicketCategory.BILLING)
                .subject("Lỗi thanh toán ca làm việc")
                .description("Tôi đã hoàn thành ca làm việc nhưng chưa nhận được tiền thanh toán từ nhà tổ chức")
                .build();

        SupportTicketResponseDto res = supportTicketService.createTicket(userId, req);

        assertThat(res).isNotNull();
        assertThat(res.getCategory()).isEqualTo(TicketCategory.BILLING);
        assertThat(res.getPriority()).isEqualTo(TicketPriority.HIGH);
        assertThat(res.getReferenceNo()).startsWith("TKT-");
        assertThat(res.getSlaDeadline()).isAfter(Instant.now().plus(3, ChronoUnit.HOURS));
        assertThat(res.getSlaDeadline()).isBefore(Instant.now().plus(5, ChronoUnit.HOURS));

        verify(supportTicketRepository).save(any(SupportTicket.class));
        verify(supportTicketMessageRepository).save(any(SupportTicketMessage.class));
        verify(auditLogService).logAction(any(AuditLog.class));
    }

    @Test
    @DisplayName("2. Submit OTHER -> Priority LOW, deadline ~ now + 3d")
    void testCreateTicketOther_LowPriority() {
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> {
            SupportTicket t = invocation.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        CreateTicketRequestDto req = CreateTicketRequestDto.builder()
                .category(TicketCategory.OTHER)
                .subject("Thắc mắc góp ý ứng dụng")
                .description("Ứng dụng chạy rất tốt nhưng giao diện nên bổ sung chế độ tối (dark mode) trong tương lai")
                .build();

        SupportTicketResponseDto res = supportTicketService.createTicket(userId, req);

        assertThat(res.getPriority()).isEqualTo(TicketPriority.LOW);
        assertThat(res.getSlaDeadline()).isAfter(Instant.now().plus(2, ChronoUnit.DAYS));
        assertThat(res.getSlaDeadline()).isBefore(Instant.now().plus(4, ChronoUnit.DAYS));
    }

    @Test
    @DisplayName("3. Submit TECHNICAL -> Priority MEDIUM, deadline ~ now + 1d")
    void testCreateTicketTechnical_MediumPriority() {
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> {
            SupportTicket t = invocation.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        CreateTicketRequestDto req = CreateTicketRequestDto.builder()
                .category(TicketCategory.TECHNICAL)
                .subject("Không thể tải lên ảnh bằng chứng")
                .description("Hệ thống liên tục báo lỗi kết nối khi tôi ấn nút tải ảnh lên trong phần hồ sơ")
                .build();

        SupportTicketResponseDto res = supportTicketService.createTicket(userId, req);

        assertThat(res.getPriority()).isEqualTo(TicketPriority.MEDIUM);
        assertThat(res.getSlaDeadline()).isAfter(Instant.now().plus(20, ChronoUnit.HOURS));
        assertThat(res.getSlaDeadline()).isBefore(Instant.now().plus(28, ChronoUnit.HOURS));
    }

    @Test
    @DisplayName("4. User thường reply với isInternal=true -> ném BadRequestException")
    void testReplyNormalUser_WithInternalFlag_ThrowsBadRequest() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .status(TicketStatus.OPEN)
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));

        ReplyTicketRequestDto req = ReplyTicketRequestDto.builder()
                .body("Ghi chú thử nghiệm nội bộ")
                .isInternal(true)
                .build();

        assertThatThrownBy(() -> supportTicketService.reply(ticketId, userId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Người dùng thường không được tạo ghi chú nội bộ");
    }

    @Test
    @DisplayName("5. Reply khi ticket CLOSED -> ném BadRequestException")
    void testReplyClosedTicket_ThrowsBadRequest() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .status(TicketStatus.CLOSED)
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

        ReplyTicketRequestDto req = ReplyTicketRequestDto.builder()
                .body("Tôi vẫn muốn hỏi thêm thông tin")
                .build();

        assertThatThrownBy(() -> supportTicketService.reply(ticketId, userId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Phiếu hỗ trợ đã đóng, không thể phản hồi");
    }

    @Test
    @DisplayName("6. User lạ không có quyền xem hoặc reply ticket -> ném BadRequestException")
    void testStrangerAccessTicket_ThrowsBadRequest() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .status(TicketStatus.OPEN)
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(strangerId)).thenReturn(Optional.of(strangerUser));

        assertThatThrownBy(() -> supportTicketService.getTicketDetail(ticketId, strangerId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn không có quyền xem phiếu hỗ trợ này");

        ReplyTicketRequestDto req = ReplyTicketRequestDto.builder()
                .body("Tôi trả lời hộ người khác")
                .build();

        assertThatThrownBy(() -> supportTicketService.reply(ticketId, strangerId, req))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Bạn không có quyền phản hồi phiếu hỗ trợ này");
    }

    @Test
    @DisplayName("7. Phân công ticket: OPEN -> IN_PROGRESS; phân công role không phải CC/Admin -> ném BadRequestException")
    void testAssignTicket() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .status(TicketStatus.OPEN)
                .referenceNo("TKT-20261031-ABCD")
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(ccId)).thenReturn(Optional.of(ccUser));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // CC tự nhận xử lý (targetCcUserId = null)
        SupportTicketResponseDto res = supportTicketService.assignTicket(ticketId, ccId, new AssignTicketRequestDto(null));

        assertThat(res.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        assertThat(res.getAssignedTo()).isEqualTo(ccId);
        verify(notificationRepository).save(any(Notification.class));

        // Thử phân công cho người dùng bình thường (không phải CC)
        when(userRepository.findById(strangerId)).thenReturn(Optional.of(strangerUser));
        AssignTicketRequestDto invalidAssignReq = new AssignTicketRequestDto(strangerId);

        assertThatThrownBy(() -> supportTicketService.assignTicket(ticketId, ccId, invalidAssignReq))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Người nhận phân công phải thuộc Bộ phận Chăm sóc khách hàng hoặc Quản trị viên");
    }

    @Test
    @DisplayName("8. Hàng đợi: Ticket có SLA risk xếp trước ticket không risk")
    void testGetQueue_SlaRiskSorting() {
        Instant now = Instant.now();

        // Ticket 1: Hết hạn trong 2 giờ tới (SLA at risk)
        SupportTicket ticket1 = SupportTicket.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .status(TicketStatus.OPEN)
                .slaDeadline(now.plus(2, ChronoUnit.HOURS))
                .createdAt(now.minus(2, ChronoUnit.HOURS))
                .build();

        // Ticket 2: Hạn còn 48 giờ (Không risk), nhưng tạo sớm hơn
        SupportTicket ticket2 = SupportTicket.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .status(TicketStatus.OPEN)
                .slaDeadline(now.plus(48, ChronoUnit.HOURS))
                .createdAt(now.minus(5, ChronoUnit.HOURS))
                .build();

        when(supportTicketRepository.findByStatusInOrderBySlaDeadlineAsc(anyList()))
                .thenReturn(List.of(ticket2, ticket1));

        List<SupportTicketQueueItemDto> queue = supportTicketService.getQueue();

        assertThat(queue).hasSize(2);
        // Ticket 1 phải được xếp lên đầu do slaAtRisk = true
        assertThat(queue.get(0).getId()).isEqualTo(ticket1.getId());
        assertThat(queue.get(0).getSlaAtRisk()).isTrue();
        assertThat(queue.get(1).getId()).isEqualTo(ticket2.getId());
        assertThat(queue.get(1).getSlaAtRisk()).isFalse();
    }

    @Test
    @DisplayName("9. Customer Care đóng ticket -> CLOSED + resolvedBy + closedAt")
    void testCloseTicket_ByCustomerCare() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .referenceNo("TKT-20261031-1111")
                .status(TicketStatus.IN_PROGRESS)
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(ccId)).thenReturn(Optional.of(ccUser));
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CloseTicketRequestDto req = CloseTicketRequestDto.builder()
                .rationale("Đã hướng dẫn người dùng khôi phục tài khoản thành công qua số điện thoại")
                .build();

        SupportTicketResponseDto res = supportTicketService.closeTicket(ticketId, ccId, req);

        assertThat(res.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(res.getResolvedBy()).isEqualTo(ccId);
        assertThat(res.getClosedAt()).isNotNull();

        verify(supportTicketRepository).save(any(SupportTicket.class));
        verify(supportTicketMessageRepository).save(any(SupportTicketMessage.class));
        verify(notificationRepository).save(any(Notification.class));
        verify(auditLogService).logAction(any(AuditLog.class));
    }

    @Test
    @DisplayName("10. Người dùng nộp tự markResolved -> CLOSED + resolvedBy = userId")
    void testMarkResolved_ByUser() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .referenceNo("TKT-20261031-2222")
                .status(TicketStatus.OPEN)
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SupportTicketResponseDto res = supportTicketService.markResolved(ticketId, userId);

        assertThat(res.getStatus()).isEqualTo(TicketStatus.CLOSED);
        assertThat(res.getResolvedBy()).isEqualTo(userId);
        assertThat(res.getClosedAt()).isNotNull();

        // Nếu người lạ thử gọi markResolved -> ném lỗi
        SupportTicket ticketToFail = SupportTicket.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .status(TicketStatus.OPEN)
                .build();
        when(supportTicketRepository.findById(ticketToFail.getId())).thenReturn(Optional.of(ticketToFail));

        assertThatThrownBy(() -> supportTicketService.markResolved(ticketToFail.getId(), strangerId))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Chỉ người gửi phiếu hỗ trợ mới được đánh dấu đã giải quyết");
    }

    @Test
    @DisplayName("11. Lọc tin nhắn: Người dùng thường không thấy internal note, CC/Admin thấy đầy đủ")
    void testInternalNoteFiltering_UserCannotSee_CcCanSee() {
        UUID ticketId = UUID.randomUUID();
        SupportTicket ticket = SupportTicket.builder()
                .id(ticketId)
                .userId(userId)
                .referenceNo("TKT-20261031-3333")
                .status(TicketStatus.OPEN)
                .build();

        SupportTicketMessage publicMsg = SupportTicketMessage.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .senderId(userId)
                .body("Tin nhắn công khai từ người dùng")
                .isInternal(false)
                .createdAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();

        SupportTicketMessage internalMsg = SupportTicketMessage.builder()
                .id(UUID.randomUUID())
                .ticketId(ticketId)
                .senderId(ccId)
                .body("Ghi chú nội bộ của chuyên viên CSKH: Cần check thêm log thanh toán")
                .isInternal(true)
                .createdAt(Instant.now())
                .build();

        when(supportTicketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));
        when(userRepository.findById(ccId)).thenReturn(Optional.of(ccUser));
        when(supportTicketMessageRepository.findByTicketIdOrderByCreatedAtAsc(ticketId))
                .thenReturn(List.of(publicMsg, internalMsg));

        // 1. User thường (owner) xem chi tiết -> chỉ thấy 1 tin nhắn công khai, không thấy internal note
        SupportTicketResponseDto userView = supportTicketService.getTicketDetail(ticketId, userId);
        assertThat(userView.getMessages()).hasSize(1);
        assertThat(userView.getMessages().get(0).getBody()).isEqualTo("Tin nhắn công khai từ người dùng");
        assertThat(userView.getMessages().get(0).getIsInternal()).isFalse();

        // 2. Customer Care xem chi tiết -> thấy đầy đủ 2 tin nhắn (bao gồm cả internal note)
        SupportTicketResponseDto ccView = supportTicketService.getTicketDetail(ticketId, ccId);
        assertThat(ccView.getMessages()).hasSize(2);
        assertThat(ccView.getMessages()).anyMatch(m -> Boolean.TRUE.equals(m.getIsInternal()));
    }

    @Test
    @DisplayName("12. Phân tầng hàng đợi: getQueueForCc chỉ lấy ticket được gán cho đúng CC này")
    void testGetQueueForCc() {
        SupportTicket assignedTicket = SupportTicket.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .assignedTo(ccId)
                .status(TicketStatus.IN_PROGRESS)
                .slaDeadline(Instant.now().plus(4, ChronoUnit.HOURS))
                .createdAt(Instant.now().minus(1, ChronoUnit.HOURS))
                .build();

        when(supportTicketRepository.findByStatusInAndAssignedTo(anyList(), eq(ccId)))
                .thenReturn(List.of(assignedTicket));

        List<SupportTicketQueueItemDto> myQueue = supportTicketService.getQueueForCc(ccId);

        assertThat(myQueue).hasSize(1);
        assertThat(myQueue.get(0).getId()).isEqualTo(assignedTicket.getId());
        assertThat(myQueue.get(0).getAssignedTo()).isEqualTo(ccId);
        verify(supportTicketRepository).findByStatusInAndAssignedTo(anyList(), eq(ccId));
    }

    @Test
    @DisplayName("13. Lấy danh sách nhân sự Customer Care kèm số lượng phiếu đang xử lý")
    void testGetCustomerCareStaff() {
        User cc1 = User.builder().userId(UUID.randomUUID()).fullName("Nguyễn Văn A").email("nva@cani.vn").role(UserRole.CUSTOMER_CARE).build();
        User cc2 = User.builder().userId(UUID.randomUUID()).fullName("Trần Thị B").email("ttb@cani.vn").role(UserRole.CUSTOMER_CARE).build();

        when(userRepository.findByRole(UserRole.CUSTOMER_CARE)).thenReturn(List.of(cc1, cc2));
        when(supportTicketRepository.countByStatusInAndAssignedTo(anyList(), eq(cc1.getUserId()))).thenReturn(3L);
        when(supportTicketRepository.countByStatusInAndAssignedTo(anyList(), eq(cc2.getUserId()))).thenReturn(1L);

        var staffList = supportTicketService.getCustomerCareStaff();

        assertThat(staffList).hasSize(2);
        assertThat(staffList.get(0).getUserId()).isEqualTo(cc1.getUserId());
        assertThat(staffList.get(0).getAssignedCount()).isEqualTo(3L);
        assertThat(staffList.get(1).getUserId()).isEqualTo(cc2.getUserId());
        assertThat(staffList.get(1).getAssignedCount()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Upload attachment thành công cho định dạng ảnh hoặc tài liệu hợp lệ")
    void testUploadAttachment_Success() {
        MockMultipartFile imageFile = new MockMultipartFile(
                "file",
                "evidence.png",
                "image/png",
                "fake image content".getBytes()
        );

        String url = supportTicketService.uploadAttachment(imageFile);
        assertThat(url).isNotNull();
        assertThat(url).startsWith("/api/v1/support/tickets/attachments/tkt_");
        assertThat(url).endsWith(".png");

        MockMultipartFile docFile = new MockMultipartFile(
                "file",
                "contract.pdf",
                "application/pdf",
                "fake pdf content".getBytes()
        );

        String docUrl = supportTicketService.uploadAttachment(docFile);
        assertThat(docUrl).isNotNull();
        assertThat(docUrl).startsWith("/api/v1/support/tickets/attachments/tkt_");
        assertThat(docUrl).endsWith(".pdf");
    }

    @Test
    @DisplayName("Upload attachment ném lỗi khi file rỗng")
    void testUploadAttachment_EmptyFile() {
        MockMultipartFile emptyFile = new MockMultipartFile(
                "file",
                "empty.png",
                "image/png",
                new byte[0]
        );

        assertThatThrownBy(() -> supportTicketService.uploadAttachment(emptyFile))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("không được để trống");
    }

    @Test
    @DisplayName("Upload attachment ném lỗi khi định dạng tệp không được hỗ trợ (vd .exe)")
    void testUploadAttachment_InvalidExtension() {
        MockMultipartFile exeFile = new MockMultipartFile(
                "file",
                "virus.exe",
                "application/octet-stream",
                "fake binary".getBytes()
        );

        assertThatThrownBy(() -> supportTicketService.uploadAttachment(exeFile))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Chỉ chấp nhận các định dạng tệp");
    }

    @Test
    @DisplayName("Load attachment ném lỗi khi tên file chứa ký tự path traversal")
    void testLoadAttachment_PathTraversal() {
        assertThatThrownBy(() -> supportTicketService.loadAttachment("../secret.txt"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Tên tệp không hợp lệ");
    }

    @Test
    @DisplayName("Escalate chat sang ticket: liên kết conversationId, cập nhật activeTicketId và lưu tin nhắn hệ thống")
    void testEscalateChatToTicket_Success() {
        UUID conversationId = UUID.randomUUID();
        SupportConversation conversation = SupportConversation.builder()
                .id(conversationId)
                .userId(userId)
                .build();

        when(supportConversationRepository.findById(conversationId)).thenReturn(Optional.of(conversation));
        when(userRepository.findById(userId)).thenReturn(Optional.of(normalUser));
        when(userRepository.findById(ccId)).thenReturn(Optional.of(ccUser));
        when(supportTicketRepository.save(any(SupportTicket.class))).thenAnswer(invocation -> {
            SupportTicket t = invocation.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        EscalateChatToTicketRequestDto request = EscalateChatToTicketRequestDto.builder()
                .category(TicketCategory.BILLING)
                .priority(TicketPriority.HIGH)
                .subject("Khiếu nại đối soát thù lao từ Live Chat")
                .customDescription("Khách hàng khiếu nại chưa nhận được tiền ca tối qua.")
                .build();

        SupportTicketResponseDto res = supportTicketService.escalateChatToTicket(conversationId, request, ccId);

        assertThat(res).isNotNull();
        assertThat(res.getCategory()).isEqualTo(TicketCategory.BILLING);
        assertThat(res.getPriority()).isEqualTo(TicketPriority.HIGH);
        assertThat(res.getConversationId()).isEqualTo(conversationId);
        assertThat(conversation.getActiveTicketId()).isEqualTo(res.getId());

        verify(supportConversationRepository).save(conversation);
        verify(supportTicketMessageRepository).save(any(SupportTicketMessage.class));
        verify(supportMessageRepository).save(any(SupportMessage.class));
    }

    @Test
    @DisplayName("Phân công ticket đã CLOSED -> ném BadRequestException")
    void testAssignTicket_ThrowsWhenClosed() {
        UUID closedTicketId = UUID.randomUUID();
        SupportTicket closedTicket = SupportTicket.builder()
                .id(closedTicketId)
                .userId(userId)
                .status(TicketStatus.CLOSED)
                .slaDeadline(Instant.now().plus(4, ChronoUnit.HOURS))
                .build();

        when(supportTicketRepository.findById(closedTicketId)).thenReturn(Optional.of(closedTicket));
        when(userRepository.findById(ccId)).thenReturn(Optional.of(ccUser));

        assertThatThrownBy(() -> supportTicketService.assignTicket(closedTicketId, ccId, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Không thể phân công phiếu hỗ trợ đã đóng");
    }
}
