package com.cani.service;

import com.cani.dto.payment.ConfirmPaymentRequestDto;
import com.cani.dto.payment.DeclarePaymentRequestDto;
import com.cani.dto.payment.PaymentResponseDto;
import com.cani.entity.*;
import com.cani.entity.enums.AssignmentStatus;
import com.cani.entity.enums.DisputeOutcome;
import com.cani.entity.enums.DisputeStatus;
import com.cani.entity.enums.NotificationType;
import com.cani.entity.enums.PaymentStatus;
import com.cani.entity.enums.WorkerConfirmStatus;
import com.cani.exception.AppException;
import com.cani.exception.ResourceNotFoundException;
import com.cani.repository.AttendanceLogRepository;
import com.cani.repository.DisputeRepository;
import com.cani.repository.PaymentRepository;
import com.cani.repository.PaymentTransactionRepository;
import com.cani.repository.ShiftAssignmentRepository;
import com.cani.repository.ShiftRepository;
import com.cani.util.VietQrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service quản lý thanh toán trực tiếp (Direct Payment) giữa EO và Worker.
 * Tuân thủ tuyệt đối quy định Non-Escrow (Mục 11 & 12 trong Báo cáo tổng quan dự án):
 * CANi là nền tảng điều phối, không giữ tiền cọc ký quỹ (Escrow) của EO và Worker.
 * EO chi trả tiền thù lao trực tiếp cho Worker (tiền mặt / chuyển khoản ngân hàng ngoài).
 * Nền tảng ghi nhận khai báo đối soát (Payment Declaration) và hỗ trợ xác nhận/khiếu nại (Dispute).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DirectPaymentService {

    private final PaymentRepository paymentRepository;
    private final ShiftAssignmentRepository assignmentRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private com.cani.repository.EventRepository eventRepository;

    @Autowired(required = false)
    private NotificationService notificationService;

    @org.springframework.context.annotation.Lazy
    @Autowired(required = false)
    private DisputeService disputeService;

    @Autowired(required = false)
    private DisputeRepository disputeRepository;

    @Autowired(required = false)
    private EmailService emailService;

    @Autowired(required = false)
    private PaymentTransactionRepository paymentTransactionRepository;

    @Autowired(required = false)
    private AuditLogService auditLogService;

    @Autowired(required = false)
    private AttendanceLogRepository attendanceLogRepository;

    private static final long UNVERIFIED_OVERDUE_DAYS = 7L;

    public static boolean isAttendedStatus(AssignmentStatus status) {
        return status == AssignmentStatus.CHECKED_IN || status == AssignmentStatus.COMPLETED;
    }

    private boolean hasValidCheckin(UUID assignmentId) {
        if (attendanceLogRepository == null) {
            return true;
        }
        if (assignmentId == null) {
            return false;
        }
        return attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId)
                .map(AttendanceLog::getCheckinTime)
                .isPresent();
    }

    private boolean hasRealMoneyActivity(Payment p) {
        if (p == null) {
            return false;
        }
        boolean hasDeclared = p.getDeclaredAmount() != null
                && p.getDeclaredAmount().compareTo(BigDecimal.ZERO) > 0;
        boolean hasConfirmed = p.getConfirmedReceivedAmount() != null
                && p.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) > 0;
        return hasDeclared || hasConfirmed;
    }

    private boolean isUnpaidPhantomPayment(Payment p, ShiftAssignment assignment, AttendanceLog attLog) {
        if (p == null) {
            return true;
        }
        boolean unpaidStatus = p.getStatus() == PaymentStatus.NOT_DECLARED
                || p.getStatus() == PaymentStatus.UNVERIFIED;
        if (!unpaidStatus || hasRealMoneyActivity(p)) {
            return false;
        }
        if (assignment == null || !isAttendedStatus(assignment.getStatus())) {
            return true;
        }
        return attendanceLogRepository != null && (attLog == null || attLog.getCheckinTime() == null);
    }

    /**
     * Xóa bản ghi Payment chưa khai báo (NOT_DECLARED, chưa có tiền khai báo/xác nhận và chưa có giao dịch)
     * khi phân công chuyển sang NO_SHOW hoặc CANCELLED.
     */
    @Transactional
    public void deleteUndeclaredPaymentForAssignment(UUID assignmentId) {
        if (assignmentId == null) {
            return;
        }
        paymentRepository.findByAssignmentId(assignmentId).ifPresent(payment -> {
            boolean isNotDeclared = payment.getStatus() == PaymentStatus.NOT_DECLARED;
            boolean noDeclaredMoney = payment.getDeclaredAmount() == null
                    || payment.getDeclaredAmount().compareTo(BigDecimal.ZERO) == 0;
            boolean noConfirmedMoney = payment.getConfirmedReceivedAmount() == null
                    || payment.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) == 0;
            boolean hasTransactions = false;
            if (paymentTransactionRepository != null && payment.getPaymentId() != null) {
                List<PaymentTransaction> txs = paymentTransactionRepository
                        .findByPayment_PaymentIdOrderBySequenceNoAsc(payment.getPaymentId());
                hasTransactions = txs != null && !txs.isEmpty();
            }
            if (isNotDeclared && noDeclaredMoney && noConfirmedMoney && !hasTransactions) {
                paymentRepository.delete(payment);
                log.info("Đã xóa bản ghi Payment chưa khai báo {} của assignment {} (NO_SHOW/CANCELLED)",
                        payment.getPaymentId(), assignmentId);
            }
        });
    }

    /**
     * Khởi tạo bản ghi Payment khi Worker đã điểm danh vào ca (CHECKED_IN / COMPLETED)
     */
    @Transactional
    public Payment createInitialPayment(ShiftAssignment assignment) {
        if (assignment == null || !isAttendedStatus(assignment.getStatus())) {
            log.warn(
                    "Bỏ qua khởi tạo Payment vì phân công {} chưa điểm danh vào ca (status={})",
                    assignment != null ? assignment.getAssignmentId() : null,
                    assignment != null ? assignment.getStatus() : null
            );
            return null;
        }
        if (attendanceLogRepository != null && !hasValidCheckin(assignment.getAssignmentId())) {
            log.warn(
                    "Bỏ qua khởi tạo Payment vì phân công {} chưa có thời điểm điểm danh vào ca (checkinTime=null)",
                    assignment.getAssignmentId()
            );
            return null;
        }
        if (assignment.getAssignmentId() != null) {
            java.util.Optional<Payment> existing = paymentRepository.findByAssignmentId(assignment.getAssignmentId());
            if (existing != null && existing.isPresent()) {
                return existing.get();
            }
        }

        Shift shift = assignment.getShift();
        Event event = shift != null ? shift.getEvent() : null;
        EventOrganizer eo = event != null ? event.getEventOrganizer() : null;
        Worker worker = assignment.getWorker();

        if (eo == null || worker == null || shift == null) {
            log.warn(
                    "Không đủ thông tin để tạo bản ghi Payment cho assignment {}",
                    assignment.getAssignmentId()
            );
            return null;
        }

        BigDecimal agreedAmount = calculatePlannedAgreedAmount(shift, assignment);

        Payment payment = Payment.builder()
                .eventId(event.getEventId())
                .shiftId(shift.getShiftId())
                .assignmentId(assignment.getAssignmentId())
                .eventOrganizer(eo)
                .worker(worker)
                .agreedAmount(agreedAmount)
                .confirmedReceivedAmount(BigDecimal.ZERO)
                .remainingAmount(agreedAmount)
                .status(PaymentStatus.NOT_DECLARED)
                .build();

        return paymentRepository.save(payment);
    }

    /**
     * Tính thù lao dự kiến theo giờ kế hoạch của ca + phụ cấp + thưởng khẩn cấp.
     */
    private BigDecimal calculatePlannedAgreedAmount(Shift shift, ShiftAssignment assignment) {
        if (shift == null || shift.getHourlyWage() == null
                || shift.getStartTime() == null || shift.getEndTime() == null) {
            return BigDecimal.ZERO;
        }
        long minutes = Math.max(
                30,
                Duration.between(shift.getStartTime(), shift.getEndTime()).toMinutes()
        );
        BigDecimal hours = BigDecimal.valueOf(minutes)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        BigDecimal shiftAllowance = shift.getAllowance() != null
                ? shift.getAllowance()
                : BigDecimal.ZERO;
        BigDecimal emergencyBonus = (assignment != null && assignment.getEmergencyBonus() != null)
                ? assignment.getEmergencyBonus()
                : BigDecimal.ZERO;
        return shift.getHourlyWage().multiply(hours)
                .add(shiftAllowance)
                .add(emergencyBonus);
    }

    /**
     * EO khai báo đã thanh toán trực tiếp cho Worker sau khi hoàn thành ca làm
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SupabaseStorageService supabaseStorageService;

    private static final String PAYMENT_PROOF_UPLOAD_DIR = "uploads/payments";

    public String uploadPaymentProof(UUID eoUserId, org.springframework.web.multipart.MultipartFile file) {
        String ext = com.cani.service.media.MediaValidationHelper.validateImage(
                file,
                com.cani.service.media.MediaValidationHelper.MAX_IMAGE_5MB,
                com.cani.service.media.MediaValidationHelper.STANDARD_IMAGE_EXTS,
                false,
                "Tệp chứng từ thanh toán không được để trống"
        );
        try {
            String savedFilename = "pay_" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
            return supabaseStorageService != null
                    ? supabaseStorageService.uploadEvidenceWithLocalFallback(
                            "payments", eoUserId, PAYMENT_PROOF_UPLOAD_DIR, "/api/v1/payments/proofs/", savedFilename, file)
                    : SupabaseStorageService.saveLocally(
                            PAYMENT_PROOF_UPLOAD_DIR, "/api/v1/payments/proofs/", savedFilename, file);
        } catch (java.io.IOException e) {
            log.error("Lỗi khi lưu tệp chứng từ thanh toán: {}", e.getMessage(), e);
            throw new com.cani.exception.BadRequestException("Không thể lưu tệp chứng từ thanh toán. Vui lòng thử lại.");
        }
    }

    public org.springframework.core.io.Resource loadPaymentProof(String filename) {
        try {
            if (filename == null || filename.contains("..") || filename.contains("/") || filename.contains("\\")) {
                throw new com.cani.exception.BadRequestException("Tên tệp không hợp lệ");
            }
            java.nio.file.Path basePath = java.nio.file.Paths.get(PAYMENT_PROOF_UPLOAD_DIR).toAbsolutePath().normalize();
            java.nio.file.Path filePath = basePath.resolve(filename).normalize();
            if (!filePath.startsWith(basePath)) {
                throw new com.cani.exception.BadRequestException("Đường dẫn tệp không hợp lệ");
            }
            org.springframework.core.io.Resource resource = new org.springframework.core.io.UrlResource(filePath.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            }
            throw new com.cani.exception.ResourceNotFoundException("Không tìm thấy tệp chứng từ: " + filename);
        } catch (java.net.MalformedURLException e) {
            throw new com.cani.exception.ResourceNotFoundException("Đường dẫn tệp không hợp lệ: " + filename);
        }
    }

    @Transactional
    public PaymentResponseDto declarePayment(UUID eoId, DeclarePaymentRequestDto dto) {
        ShiftAssignment assignment = assignmentRepository.findByIdForUpdate(dto.getAssignmentId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy phân công công việc: " + dto.getAssignmentId()
                ));

        Shift shift = assignment.getShift();
        Event event = shift != null ? shift.getEvent() : null;
        EventOrganizer assignmentEo = event != null ? event.getEventOrganizer() : null;
        UUID assignmentEoId = assignmentEo != null ? assignmentEo.getEoId() : null;
        if (assignmentEoId == null || assignment.getWorker() == null) {
            throw new com.cani.exception.BadRequestException(
                    "Không đủ thông tin sự kiện/ca làm hoặc nhân sự để khởi tạo thanh toán."
            );
        }
        if (!assignmentEoId.equals(eoId)) {
            throw new com.cani.exception.AppException(
                    "Bạn không có quyền khai báo thanh toán cho phân công này.",
                    HttpStatus.FORBIDDEN
            );
        }
        if (shift.getStatus() == com.cani.entity.enums.ShiftStatus.CANCELLED
                || (event != null && event.getStatus() == com.cani.entity.enums.EventStatus.CANCELLED)) {
            throw new com.cani.exception.BadRequestException(
                    "Ca làm việc hoặc sự kiện đã bị hủy, không thể khai báo thanh toán."
            );
        }
        if (!isAttendedStatus(assignment.getStatus())) {
            throw new com.cani.exception.BadRequestException(
                    "Nhân sự chưa điểm danh vào ca hoặc đã hủy/vắng mặt nên chưa đủ điều kiện khai báo thanh toán."
            );
        }
        AttendanceLog attLog = (attendanceLogRepository != null && assignment.getAssignmentId() != null)
                ? attendanceLogRepository.findByShiftAssignment_AssignmentId(assignment.getAssignmentId()).orElse(null)
                : null;
        if (attendanceLogRepository != null && (attLog == null || attLog.getCheckinTime() == null)) {
            throw new com.cani.exception.BadRequestException(
                    "Nhân sự chưa điểm danh vào ca nên chưa đủ điều kiện khai báo thanh toán."
            );
        }
        Payment existingPayment = findPaymentForUpdate(dto.getAssignmentId()).orElse(null);
        boolean allowPostDisputeSettlement = existingPayment != null
                && (existingPayment.getStatus() == PaymentStatus.DISPUTED
                        || existingPayment.getStatus() == PaymentStatus.CONFIRMED_PARTIAL);
        if (!Boolean.TRUE.equals(assignment.getEoConfirmed()) && !allowPostDisputeSettlement) {
            throw new com.cani.exception.BadRequestException(
                    "Vui lòng bấm Duyệt công (xác nhận hoàn thành công việc) "
                            + "cho nhân sự trước khi khai báo thanh toán."
            );
        }

        Payment payment = existingPayment != null
                ? existingPayment
                : createInitialPaymentSafely(assignment, dto.getAssignmentId());

        if (payment == null || payment.getEventOrganizer() == null) {
            throw new com.cani.exception.BadRequestException(
                    "Không đủ thông tin sự kiện/ca làm hoặc nhân sự để khởi tạo thanh toán."
            );
        }

        if (!payment.getEventOrganizer().getEoId().equals(eoId)) {
            throw new com.cani.exception.AppException(
                    "Bạn không có quyền khai báo thanh toán cho phân công này.",
                    HttpStatus.FORBIDDEN
            );
        }

        validateCanDeclarePayment(payment);

        if (com.cani.service.media.MediaValidationHelper.isBase64DataUri(dto.getPaymentProofUrl())) {
            throw new com.cani.exception.BadRequestException(
                    "Không hỗ trợ lưu chứng từ dạng Base64. Vui lòng tải tệp ảnh lên máy chủ.");
        }

        Instant now = Instant.now();
        BigDecimal batchAmount = dto.getDeclaredAmount();

        BigDecimal agreed = payment.getAgreedAmount() != null ? payment.getAgreedAmount() : BigDecimal.ZERO;
        BigDecimal plannedAgreed = calculatePlannedAgreedAmount(shift, assignment);
        BigDecimal maxAllowedAgreed = (payment.getStatus() != PaymentStatus.DISPUTED && plannedAgreed.compareTo(agreed) > 0)
                ? plannedAgreed
                : agreed;
        BigDecimal confirmed = payment.getConfirmedReceivedAmount() != null
                ? payment.getConfirmedReceivedAmount()
                : BigDecimal.ZERO;

        BigDecimal cumulativeDeclared = batchAmount;
        if (paymentTransactionRepository != null && payment.getPaymentId() != null) {
            PaymentTransaction latest = paymentTransactionRepository
                    .findTopByPayment_PaymentIdOrderBySequenceNoDesc(payment.getPaymentId())
                    .orElse(null);
            if (latest != null && dto.getExternalRef() != null && !dto.getExternalRef().isBlank()
                    && dto.getExternalRef().equals(latest.getExternalRef())
                    && batchAmount.compareTo(latest.getDeclaredAmount()) == 0
                    && Objects.equals(dto.getPaymentMethod(), latest.getPaymentMethod())
                    && Objects.equals(dto.getPaymentProofUrl(), latest.getPaymentProofUrl())) {
                return mapToDto(payment, shift, event, assignment, attLog);
            }
            // Một khoản đang chờ xác nhận chỉ có một đợt mở để cập nhật chứng từ.
            boolean updatingPending = payment.getStatus() == PaymentStatus.DECLARED_PENDING_WORKER
                    && latest != null && latest.getWorkerConfirmStatus() == null;
            List<PaymentTransaction> existingTxs = paymentTransactionRepository
                    .findByPayment_PaymentIdOrderBySequenceNoAsc(payment.getPaymentId());
            if (existingTxs != null && !existingTxs.isEmpty()) {
                BigDecimal previousTotal = existingTxs.stream()
                        .filter(t -> !updatingPending || !Objects.equals(t.getSequenceNo(), latest.getSequenceNo()))
                        .map(PaymentTransaction::getDeclaredAmount)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                cumulativeDeclared = previousTotal.add(batchAmount);
            } else if (payment.getDeclaredAmount() != null
                    && (payment.getStatus() == PaymentStatus.CONFIRMED_PARTIAL || payment.getStatus() == PaymentStatus.DISPUTED)) {
                cumulativeDeclared = payment.getDeclaredAmount().add(batchAmount);
            }
            if (maxAllowedAgreed.compareTo(BigDecimal.ZERO) > 0 && cumulativeDeclared.compareTo(maxAllowedAgreed) > 0) {
                throw new com.cani.exception.BadRequestException(
                        "Tổng số tiền khai báo (" + cumulativeDeclared.toPlainString()
                                + " đ) không được vượt quá thù lao thỏa thuận ("
                                + maxAllowedAgreed.toPlainString() + " đ).");
            }
            PaymentTransaction tx = updatingPending ? latest : PaymentTransaction.builder()
                    .payment(payment)
                    .assignmentId(payment.getAssignmentId())
                    .sequenceNo(latest == null ? 1 : latest.getSequenceNo() + 1)
                    .declaredBy(payment.getEventOrganizer().getUser() != null
                            ? payment.getEventOrganizer().getUser().getUserId() : null)
                    .build();
            tx.setDeclaredAmount(batchAmount);
            tx.setPaymentMethod(dto.getPaymentMethod());
            tx.setExternalRef(dto.getExternalRef());
            tx.setPaymentProofUrl(dto.getPaymentProofUrl());
            tx.setDeclaredAt(now);
            paymentTransactionRepository.save(tx);
        } else {
            if (payment.getDeclaredAmount() != null
                    && (payment.getStatus() == PaymentStatus.CONFIRMED_PARTIAL || payment.getStatus() == PaymentStatus.DISPUTED)) {
                cumulativeDeclared = payment.getDeclaredAmount().add(batchAmount);
            }
            if (maxAllowedAgreed.compareTo(BigDecimal.ZERO) > 0 && cumulativeDeclared.compareTo(maxAllowedAgreed) > 0) {
                throw new com.cani.exception.BadRequestException(
                        "Tổng số tiền khai báo (" + cumulativeDeclared.toPlainString()
                                + " đ) không được vượt quá thù lao thỏa thuận ("
                                + maxAllowedAgreed.toPlainString() + " đ).");
            }
        }

        if (cumulativeDeclared.compareTo(agreed) > 0) {
            agreed = cumulativeDeclared;
            payment.setAgreedAmount(agreed);
        }

        payment.setDeclaredAmount(cumulativeDeclared);
        payment.setPaymentMethod(dto.getPaymentMethod());
        payment.setExternalRef(dto.getExternalRef());
        payment.setPaymentProofUrl(dto.getPaymentProofUrl());
        payment.setDeclaredAt(now);
        payment.setWorkerConfirmStatus(null);
        payment.setWorkerComment(null);
        payment.setRemainingAmount(agreed.subtract(confirmed).max(BigDecimal.ZERO));
        payment.setStatus(PaymentStatus.DECLARED_PENDING_WORKER);

        Payment saved = paymentRepository.save(payment);
        updateEventTotalPaid(saved.getEventId());
        log.info("EO {} đã khai báo thanh toán {} VND cho Worker {} (Assignment {})",
                eoId, dto.getDeclaredAmount(), payment.getWorker().getWorkerId(), dto.getAssignmentId());

        if (notificationService != null && payment.getWorker() != null
                && payment.getWorker().getUser() != null && payment.getWorker().getUser().getUserId() != null) {
            String shiftLabel = describeShift(shift, event);
            String amountText = formatVnd(dto.getDeclaredAmount());
            String methodText = describeMethod(dto.getPaymentMethod());
            boolean hasProof = dto.getPaymentProofUrl() != null && !dto.getPaymentProofUrl().isBlank();
            try {
                notificationService.createAndSend(
                        payment.getWorker().getUser().getUserId(),
                        "Ban tổ chức đã thanh toán thù lao",
                        "Ban tổ chức đã khai báo trả " + amountText + " (" + methodText + ") cho ca " + shiftLabel
                                + (hasProof ? ", kèm chứng từ." : ".") + " Vui lòng kiểm tra và phản hồi số tiền đã nhận.",
                        NotificationType.PAYMENT,
                        "ASSIGNMENT",
                        dto.getAssignmentId(),
                        buildPaymentPayload(dto.getAssignmentId(), shift, event, "PAYMENT_DECLARED")
                );
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo thanh toán tới Worker: {}", ex.getMessage());
            }

            Map<String, String> details = new java.util.LinkedHashMap<>();
            details.put("Ca làm việc", shiftLabel);
            details.put("Số tiền đã khai trả", amountText);
            details.put("Thù lao thỏa thuận", formatVnd(payment.getAgreedAmount()));
            details.put("Phương thức", methodText);
            details.put("Mã giao dịch", dto.getExternalRef());
            details.put("Thời điểm khai báo", formatInstant(saved.getDeclaredAt()));
            sendEmailAfterCommit(
                    payment.getWorker().getUser().getEmail(),
                    "[CANi] Ban tổ chức đã thanh toán thù lao ca " + shiftLabel,
                    "Ban tổ chức đã khai báo thanh toán thù lao",
                    "Xin chào " + safe(payment.getWorker().getFullName())
                            + ", Ban tổ chức vừa khai báo đã trả thù lao cho bạn. Vui lòng kiểm tra số tiền thực nhận "
                            + "và phản hồi trên ứng dụng CANi (Đã nhận đủ / Chỉ nhận một phần / Chưa nhận được).",
                    details,
                    dto.getPaymentProofUrl(),
                    "CANi ghi nhận thanh toán trực tiếp giữa Ban tổ chức và Nhân sự, không giữ tiền hộ. "
                            + "Nếu chưa nhận đủ, hãy phản hồi trên ứng dụng để hệ thống mở đối soát."
            );
        }

        return mapToDto(saved, shift, event, assignment, attLog);
    }

    private static final java.time.ZoneId VN_ZONE = java.time.ZoneId.of("Asia/Ho_Chi_Minh");
    private static final java.time.format.DateTimeFormatter VN_DATE_TIME =
            java.time.format.DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy").withZone(VN_ZONE);
    private static final String METHOD_BANK_TRANSFER = "BANK_TRANSFER";
    private static final String METHOD_CASH = "CASH";

    private String formatVnd(BigDecimal amount) {
        if (amount == null) {
            return "—";
        }
        java.text.NumberFormat nf = java.text.NumberFormat
                .getIntegerInstance(java.util.Locale.forLanguageTag("vi-VN"));
        return nf.format(amount.setScale(0, RoundingMode.HALF_UP)) + " VNĐ";
    }

    private String formatInstant(Instant instant) {
        return instant != null ? VN_DATE_TIME.format(instant) : "—";
    }

    private String describeMethod(String method) {
        if (METHOD_BANK_TRANSFER.equals(method)) {
            return "Chuyển khoản ngân hàng";
        }
        if (METHOD_CASH.equals(method)) {
            return "Tiền mặt trực tiếp";
        }
        return method != null ? method : "—";
    }

    private String describeShift(Shift shift, Event event) {
        String job = shift != null && shift.getJobType() != null ? shift.getJobType() : "ca làm";
        return event != null && event.getName() != null
                ? "\"" + job + "\" (" + event.getName() + ")"
                : "\"" + job + "\"";
    }

    private String safe(String value) {
        return value != null && !value.isBlank() ? value : "bạn";
    }

    private Map<String, String> buildPaymentPayload(
            UUID assignmentId,
            Shift shift,
            Event event,
            String type
    ) {
        Map<String, String> payload = new java.util.HashMap<>();
        payload.put("assignmentId", assignmentId.toString());
        payload.put("type", type);
        if (shift != null && shift.getShiftId() != null) {
            payload.put("shiftId", shift.getShiftId().toString());
        }
        if (event != null && event.getEventId() != null) {
            payload.put("eventId", event.getEventId().toString());
        }
        return payload;
    }

    /**
     * Gửi email sau khi transaction commit thành công: tránh gửi mail cho thao tác bị rollback
     * và không kéo dài thời gian giữ transaction vì chờ SMTP. Mọi dữ liệu đã được tính sẵn
     * thành chuỗi trước khi đăng ký callback để không chạm lazy entity ngoài session.
     */
    private void sendEmailAfterCommit(
            String toEmail,
            String subject,
            String heading,
            String intro,
            Map<String, String> details,
            String proofImage,
            String footerNote
    ) {
        if (emailService == null) {
            return;
        }
        Runnable task = () -> emailService.sendPaymentEmail(
                toEmail,
                subject,
                heading,
                intro,
                details,
                proofImage,
                footerNote
        );
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            task.run();
                        }
                    });
        } else {
            task.run();
        }
    }

    /**
     * Worker xác nhận tình trạng nhận tiền sau khi EO khai báo
     */
    @Transactional
    public PaymentResponseDto confirmPayment(
            UUID workerId,
            UUID assignmentId,
            ConfirmPaymentRequestDto dto
    ) {
        ShiftAssignment loadedAssignment = assignmentRepository != null
                ? assignmentRepository.findByIdForUpdate(assignmentId).orElse(null)
                : null;
        Payment payment = findPaymentForUpdate(assignmentId)
                .orElseThrow(() -> new com.cani.exception.ResourceNotFoundException(
                        "Không tìm thấy thông tin thanh toán cho ca làm này."
                ));

        if (!payment.getWorker().getWorkerId().equals(workerId)) {
            throw new com.cani.exception.AppException(
                    "Bạn không có quyền xác nhận thanh toán này.",
                    HttpStatus.FORBIDDEN
            );
        }

        if (payment.getStatus() == PaymentStatus.NOT_DECLARED) {
            throw new com.cani.exception.BadRequestException(
                    "Ban tổ chức chưa khai báo thanh toán thù lao (Bước 4) cho ca làm việc này.");
        }
        if (payment.getStatus() == PaymentStatus.CONFIRMED_FULL) {
            throw new com.cani.exception.BadRequestException(
                    "Khoản thanh toán này đã được xác nhận nhận đủ trước đó.");
        }
        if (payment.getStatus() != PaymentStatus.DECLARED_PENDING_WORKER
                && payment.getStatus() != PaymentStatus.CONFIRMED_PARTIAL) {
            throw new com.cani.exception.BadRequestException(
                    "Chỉ có thể xác nhận khi Ban tổ chức đã khai báo thanh toán (Trạng thái hiện tại: "
                            + payment.getStatus() + ").");
        }

        if (loadedAssignment == null || !isAttendedStatus(loadedAssignment.getStatus())) {
            throw new com.cani.exception.BadRequestException(
                    "Xác nhận thanh toán chỉ mở sau khi đã điểm danh vào ca.");
        }
        AttendanceLog loadedAttendance = (attendanceLogRepository != null && assignmentId != null)
                ? attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId).orElse(null)
                : null;
        if (attendanceLogRepository != null
                && (loadedAttendance == null || loadedAttendance.getCheckinTime() == null)) {
            throw new com.cani.exception.BadRequestException(
                    "Nhân sự chưa điểm danh vào ca nên không thể xác nhận thanh toán.");
        }
        if (loadedAssignment.getStatus() == AssignmentStatus.CHECKED_IN
                && !Boolean.TRUE.equals(loadedAssignment.getEoConfirmed())) {
            throw new com.cani.exception.BadRequestException(
                    "Ban tổ chức cần Duyệt công hoàn thành (Bước 3) trước khi xác nhận thanh toán thù lao.");
        }

        WorkerConfirmStatus confirmEnum = parseWorkerConfirmStatus(dto.getConfirmStatus());
        String normalizedConfirmStatus = confirmEnum.name();
        Instant confirmedAt = Instant.now();

        PaymentTransaction latestTx = (paymentTransactionRepository != null && payment.getPaymentId() != null)
                ? paymentTransactionRepository.findTopByPayment_PaymentIdOrderBySequenceNoDesc(payment.getPaymentId()).orElse(null)
                : null;

        if (payment.getStatus() == PaymentStatus.CONFIRMED_PARTIAL
                && latestTx != null
                && latestTx.getWorkerConfirmStatus() != null) {
            throw new com.cani.exception.BadRequestException(
                    "Đợt thanh toán này đã được bạn xác nhận một phần. Vui lòng chờ Ban tổ chức khai báo đợt chuyển khoản bổ sung tiếp theo.");
        }

        BigDecimal agreed = payment.getAgreedAmount() != null ? payment.getAgreedAmount() : BigDecimal.ZERO;
        BigDecimal existingConfirmed = payment.getConfirmedReceivedAmount() != null
                ? payment.getConfirmedReceivedAmount()
                : BigDecimal.ZERO;
        BigDecimal currentTrancheDeclared = (latestTx != null && latestTx.getDeclaredAmount() != null)
                ? latestTx.getDeclaredAmount()
                : (payment.getDeclaredAmount() != null ? payment.getDeclaredAmount() : agreed);

        BigDecimal trancheReceived;
        BigDecimal newConfirmedTotal;
        BigDecimal newRemaining;

        if (confirmEnum == WorkerConfirmStatus.RECEIVED_FULL) {
            if (dto.getReceivedAmount() != null) {
                if (dto.getReceivedAmount().compareTo(BigDecimal.ZERO) <= 0) {
                    throw new com.cani.exception.BadRequestException(
                            "Số tiền thực nhận phải lớn hơn 0.");
                }
                if (currentTrancheDeclared.compareTo(BigDecimal.ZERO) > 0
                        && dto.getReceivedAmount().compareTo(currentTrancheDeclared) > 0) {
                    throw new com.cani.exception.BadRequestException(
                            "Số tiền thực nhận của đợt này không được vượt quá số tiền Ban tổ chức đã khai báo.");
                }
            }
            trancheReceived = dto.getReceivedAmount() != null
                    ? dto.getReceivedAmount()
                    : currentTrancheDeclared;
            if (latestTx != null) {
                newConfirmedTotal = recomputeConfirmedTotal(payment.getPaymentId(), latestTx, trancheReceived);
            } else {
                newConfirmedTotal = existingConfirmed.add(trancheReceived);
                if (agreed.compareTo(BigDecimal.ZERO) > 0 && newConfirmedTotal.compareTo(agreed) > 0) {
                    newConfirmedTotal = agreed;
                }
            }
            newRemaining = BigDecimal.ZERO;
            payment.setStatus(PaymentStatus.CONFIRMED_FULL);
        } else if (confirmEnum == WorkerConfirmStatus.RECEIVED_PARTIAL) {
            if (dto.getReceivedAmount() == null || dto.getReceivedAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new com.cani.exception.BadRequestException(
                        "Vui lòng nhập số tiền thực nhận (> 0) khi xác nhận nhận một phần.");
            }
            if (currentTrancheDeclared.compareTo(BigDecimal.ZERO) > 0
                    && dto.getReceivedAmount().compareTo(currentTrancheDeclared) > 0) {
                throw new com.cani.exception.BadRequestException(
                        "Số tiền thực nhận của đợt này không được vượt quá số tiền Ban tổ chức đã khai báo.");
            }
            trancheReceived = dto.getReceivedAmount();
            if (latestTx != null) {
                newConfirmedTotal = recomputeConfirmedTotal(payment.getPaymentId(), latestTx, trancheReceived);
            } else {
                newConfirmedTotal = existingConfirmed.add(trancheReceived);
            }
            newRemaining = agreed.subtract(newConfirmedTotal).max(BigDecimal.ZERO);
            if (agreed.compareTo(BigDecimal.ZERO) > 0 && newRemaining.compareTo(BigDecimal.ZERO) == 0) {
                payment.setStatus(PaymentStatus.CONFIRMED_FULL);
            } else {
                payment.setStatus(PaymentStatus.CONFIRMED_PARTIAL);
            }
        } else {
            trancheReceived = BigDecimal.ZERO;
            if (latestTx != null) {
                newConfirmedTotal = recomputeConfirmedTotal(payment.getPaymentId(), latestTx, BigDecimal.ZERO);
            } else {
                newConfirmedTotal = existingConfirmed;
            }
            newRemaining = agreed.subtract(newConfirmedTotal).max(BigDecimal.ZERO);
            payment.setStatus(PaymentStatus.DISPUTED);
        }

        if (latestTx != null && paymentTransactionRepository != null) {
            UUID workerUserId = (payment.getWorker() != null && payment.getWorker().getUser() != null)
                    ? payment.getWorker().getUser().getUserId()
                    : null;
            latestTx.setWorkerConfirmStatus(normalizedConfirmStatus);
            latestTx.setWorkerReceivedAmount(trancheReceived);
            latestTx.setWorkerComment(dto.getComment());
            latestTx.setWorkerConfirmedBy(workerUserId);
            latestTx.setWorkerConfirmedAt(confirmedAt);
            paymentTransactionRepository.save(latestTx);
        }

        payment.setConfirmedReceivedAmount(newConfirmedTotal);
        payment.setRemainingAmount(newRemaining);
        payment.setWorkerConfirmedAt(confirmedAt);
        payment.setWorkerConfirmStatus(normalizedConfirmStatus);
        payment.setWorkerComment(dto.getComment());

        Payment saved = paymentRepository.save(payment);
        updateEventTotalPaid(saved.getEventId());

        if ("NOT_RECEIVED".equals(normalizedConfirmStatus) && disputeService != null) {
            boolean alreadyHasActiveDispute = disputeRepository != null
                    && disputeRepository.existsByAssignmentIdAndStatusIn(
                            assignmentId,
                            List.of(DisputeStatus.OPEN, DisputeStatus.INVESTIGATING, DisputeStatus.ESCALATED));
            if (!alreadyHasActiveDispute) {
                UUID workerUserId = (payment.getWorker() != null && payment.getWorker().getUser() != null)
                        ? payment.getWorker().getUser().getUserId()
                        : workerId;
                String description = (dto.getComment() != null && !dto.getComment().isBlank())
                        ? dto.getComment().trim()
                        : "Nhân sự xác nhận chưa nhận được thù lao khi kết thúc ca làm việc.";
                com.cani.dto.dispute.CreateDisputeRequestDto disputeReq =
                        com.cani.dto.dispute.CreateDisputeRequestDto.builder()
                                .assignmentId(assignmentId)
                                .type(com.cani.entity.enums.DisputeType.PAYMENT)
                                .title("Khiếu nại chưa nhận đủ thù lao")
                                .description(description)
                                .build();
                disputeService.createDispute(workerUserId, disputeReq);
                log.info("Đã tự động tạo Dispute thanh toán cho Assignment {}", assignmentId);
            }
        }

        log.info(
                "Worker {} xác nhận thanh toán: {} cho Assignment {}",
                workerId,
                normalizedConfirmStatus,
                assignmentId
        );

        Shift loadedShift = loadedAssignment != null ? loadedAssignment.getShift() : null;
        Event loadedEvent = loadedShift != null ? loadedShift.getEvent() : null;
        if (loadedEvent != null
                && loadedEvent.getEventOrganizer() != null
                && loadedEvent.getEventOrganizer().getUser() != null
                && loadedEvent.getEventOrganizer().getUser().getUserId() != null) {
            User eoUser = loadedEvent.getEventOrganizer().getUser();
            UUID eoUserId = eoUser.getUserId();
            String workerName = loadedAssignment.getWorker() != null
                    ? loadedAssignment.getWorker().getFullName()
                    : "Nhân sự";
            String shiftLabel = describeShift(loadedShift, loadedEvent);
            String title;
            String body;
            String statusLabel;
            NotificationType nType;
            if ("RECEIVED_FULL".equals(normalizedConfirmStatus)) {
                title = "Nhân sự xác nhận đã nhận đủ thù lao";
                body = workerName + " đã xác nhận nhận đủ tiền công cho ca " + shiftLabel + ".";
                statusLabel = "Đã nhận đủ";
                nType = NotificationType.PAYMENT;
            } else if ("RECEIVED_PARTIAL".equals(normalizedConfirmStatus)) {
                title = "Nhân sự báo mới nhận một phần thù lao";
                body = workerName + " phản hồi mới nhận một phần thù lao ca "
                        + shiftLabel + ". Vui lòng kiểm tra lại.";
                statusLabel = "Chỉ nhận một phần";
                nType = NotificationType.PAYMENT;
            } else {
                title = "Khiếu nại chưa nhận được thù lao";
                body = workerName + " báo chưa nhận được thù lao ca "
                        + shiftLabel + ". Hệ thống đã mở hồ sơ tranh chấp.";
                statusLabel = "Chưa nhận được (Mở tranh chấp)";
                nType = NotificationType.DISPUTE;
            }
            if (notificationService != null) {
                try {
                    notificationService.createAndSend(
                            eoUserId,
                            title,
                            body,
                            nType,
                            "SHIFT",
                            loadedShift.getShiftId(),
                            Map.of(
                                    "eventId", loadedEvent.getEventId().toString(),
                                    "shiftId", loadedShift.getShiftId().toString(),
                                    "assignmentId", assignmentId.toString()
                            )
                    );
                } catch (Exception ex) {
                    log.warn("Không thể gửi thông báo xác nhận thanh toán cho EO: {}", ex.getMessage());
                }
            }

            Map<String, String> details = new java.util.LinkedHashMap<>();
            details.put("Ca làm việc", shiftLabel);
            details.put("Nhân sự", workerName);
            details.put("Trạng thái phản hồi", statusLabel);
            details.put("Số tiền đã khai trả", formatVnd(saved.getDeclaredAmount()));
            details.put("Thù lao thỏa thuận", formatVnd(saved.getAgreedAmount()));
            details.put("Phương thức", describeMethod(saved.getPaymentMethod()));
            details.put("Mã giao dịch", saved.getExternalRef());
            details.put("Ghi chú nhân sự", dto.getComment());
            details.put("Thời điểm phản hồi", formatInstant(saved.getWorkerConfirmedAt()));
            sendEmailAfterCommit(
                    eoUser.getEmail(),
                    "[CANi] " + title + " — " + shiftLabel,
                    title,
                    body,
                    details,
                    saved.getPaymentProofUrl(),
                    "Bạn có thể xem lại chứng từ và trạng thái đối soát trực tiếp "
                            + "trong màn Quản lý ca làm việc trên CANi Web."
            );
        }

        return mapToDto(saved, loadedShift, loadedEvent, loadedAssignment, loadedAttendance);
    }

    public void updateEventTotalPaid(UUID eventId) {
        if (eventId == null || eventRepository == null) {
            return;
        }
        eventRepository.findByIdForUpdate(eventId).ifPresent(event -> {
            List<Payment> payments = paymentRepository.findByEventId(eventId);
            if (payments != null) {
                BigDecimal sum = payments.stream()
                        .filter(p -> p.getStatus() == PaymentStatus.CONFIRMED_FULL
                                || p.getStatus() == PaymentStatus.CONFIRMED_PARTIAL
                                || (p.getConfirmedReceivedAmount() != null
                                        && p.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) > 0))
                        .map(p -> {
                            if (p.getConfirmedReceivedAmount() != null
                                    && (p.getStatus() == PaymentStatus.CONFIRMED_FULL
                                            || p.getConfirmedReceivedAmount().compareTo(BigDecimal.ZERO) > 0)) {
                                return p.getConfirmedReceivedAmount();
                            }
                            return p.getDeclaredAmount() != null ? p.getDeclaredAmount() : BigDecimal.ZERO;
                        })
                        .filter(java.util.Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                event.setTotalPaid(sum);
                eventRepository.save(event);
            }
        });
    }

    @Transactional(readOnly = true)
    public List<PaymentResponseDto> getPaymentsByShift(UUID shiftId) {
        return mapListToDtos(paymentRepository.findByShiftId(shiftId));
    }

    @Transactional(readOnly = true)
    public List<PaymentResponseDto> getPaymentsByShift(UUID shiftId, UUID callerEoId, boolean isAdmin) {
        List<Payment> payments = paymentRepository.findByShiftId(shiftId);
        if (!isAdmin) {
            boolean unauthorized = payments.stream().anyMatch(p ->
                    p.getEventOrganizer() == null || !p.getEventOrganizer().getEoId().equals(callerEoId));
            if (unauthorized) {
                throw new AppException("Không tìm thấy thông tin thanh toán của ca làm việc", HttpStatus.NOT_FOUND);
            }
        }
        return mapListToDtos(payments);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponseDto> getPaymentsByEo(UUID eoId) {
        return mapListToDtos(paymentRepository.findByEventOrganizer_EoIdOrderByCreatedAtDesc(eoId));
    }

    @Transactional(readOnly = true)
    public List<PaymentResponseDto> getPaymentsByWorker(UUID workerId) {
        return mapListToDtos(paymentRepository.findByWorker_WorkerIdOrderByCreatedAtDesc(workerId));
    }

    @Transactional(readOnly = true)
    public PaymentResponseDto getPaymentByAssignment(UUID assignmentId) {
        return paymentRepository.findByAssignmentId(assignmentId)
                .map(payment -> {
                    ShiftAssignment assignment = (assignmentRepository != null && assignmentId != null)
                            ? assignmentRepository.findById(assignmentId).orElse(null)
                            : null;
                    AttendanceLog attLog = (attendanceLogRepository != null && assignmentId != null)
                            ? attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId).orElse(null)
                            : null;
                    if (isUnpaidPhantomPayment(payment, assignment, attLog)) {
                        return null;
                    }
                    return mapToDto(payment, assignment, attLog);
                })
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public PaymentResponseDto getPaymentByAssignment(UUID assignmentId, UUID callerId, boolean isAdmin) {
        Payment payment = paymentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new AppException(
                        "Không tìm thấy thông tin thanh toán của ca làm việc",
                        HttpStatus.NOT_FOUND
                ));

        if (!isAdmin) {
            boolean isWorkerOwner = payment.getWorker() != null && (
                    (payment.getWorker().getUser() != null
                            && callerId != null
                            && callerId.equals(payment.getWorker().getUser().getUserId()))
                            || (callerId != null && callerId.equals(payment.getWorker().getWorkerId()))
            );
            boolean isEoOwner = payment.getEventOrganizer() != null && (
                    (payment.getEventOrganizer().getUser() != null
                            && callerId != null
                            && callerId.equals(payment.getEventOrganizer().getUser().getUserId()))
                            || (callerId != null && callerId.equals(payment.getEventOrganizer().getEoId()))
            );
            if (!isWorkerOwner && !isEoOwner) {
                throw new AppException(
                        "Không tìm thấy thông tin thanh toán của ca làm việc",
                        HttpStatus.NOT_FOUND
                );
            }
        }

        ShiftAssignment assignment = (assignmentRepository != null && assignmentId != null)
                ? assignmentRepository.findById(assignmentId).orElse(null)
                : null;
        AttendanceLog attLog = (attendanceLogRepository != null && assignmentId != null)
                ? attendanceLogRepository.findByShiftAssignment_AssignmentId(assignmentId).orElse(null)
                : null;
        if (isUnpaidPhantomPayment(payment, assignment, attLog)) {
            throw new ResourceNotFoundException("Không tìm thấy thông tin thanh toán của ca làm việc");
        }

        return mapToDto(payment, assignment, attLog);
    }

    private List<PaymentResponseDto> mapListToDtos(List<Payment> payments) {
        if (payments == null || payments.isEmpty()) {
            return List.of();
        }
        Set<UUID> assignmentIds = payments.stream()
                .map(Payment::getAssignmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<UUID, ShiftAssignment> assignmentMap = new HashMap<>();
        if (assignmentRepository != null && !assignmentIds.isEmpty()) {
            List<ShiftAssignment> loadedAssignments = assignmentRepository.findAllById(assignmentIds);
            if (loadedAssignments != null) {
                loadedAssignments.forEach(a -> {
                    if (a != null && a.getAssignmentId() != null) {
                        assignmentMap.put(a.getAssignmentId(), a);
                    }
                });
            }
        }

        Map<UUID, AttendanceLog> attendanceMap = new HashMap<>();
        if (attendanceLogRepository != null && !assignmentIds.isEmpty()) {
            List<AttendanceLog> loadedLogs = attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(assignmentIds);
            if (loadedLogs != null) {
                loadedLogs.forEach(al -> {
                    if (al != null && al.getShiftAssignment() != null
                            && al.getShiftAssignment().getAssignmentId() != null) {
                        attendanceMap.putIfAbsent(al.getShiftAssignment().getAssignmentId(), al);
                    }
                });
            }
        }

        List<Payment> validPayments = payments.stream()
                .filter(p -> !isUnpaidPhantomPayment(
                        p,
                        p.getAssignmentId() != null ? assignmentMap.get(p.getAssignmentId()) : null,
                        p.getAssignmentId() != null ? attendanceMap.get(p.getAssignmentId()) : null
                ))
                .toList();
        if (validPayments.isEmpty()) {
            return List.of();
        }

        Map<UUID, Shift> shiftMap = new HashMap<>();
        if (shiftRepository != null) {
            Set<UUID> shiftIds = validPayments.stream()
                    .map(Payment::getShiftId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!shiftIds.isEmpty()) {
                shiftRepository.findAllById(shiftIds).forEach(s -> shiftMap.put(s.getShiftId(), s));
            }
        }

        Map<UUID, Event> eventMap = new HashMap<>();
        if (eventRepository != null) {
            Set<UUID> eventIds = validPayments.stream()
                    .map(Payment::getEventId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!eventIds.isEmpty()) {
                eventRepository.findAllById(eventIds).forEach(e -> eventMap.put(e.getEventId(), e));
            }
        }

        return validPayments.stream()
                .map(p -> {
                    ShiftAssignment assignment = p.getAssignmentId() != null ? assignmentMap.get(p.getAssignmentId()) : null;
                    AttendanceLog attLog = p.getAssignmentId() != null ? attendanceMap.get(p.getAssignmentId()) : null;
                    Shift shift = p.getShiftId() != null ? shiftMap.get(p.getShiftId()) : null;
                    if (shift == null && assignment != null) {
                        shift = assignment.getShift();
                    }
                    Event event = p.getEventId() != null ? eventMap.get(p.getEventId()) : null;
                    if (event == null && shift != null) {
                        event = shift.getEvent();
                    }
                    return mapToDto(p, shift, event, assignment, attLog);
                })
                .collect(Collectors.toList());
    }

    private PaymentResponseDto mapToDto(Payment p) {
        ShiftAssignment assignment = (assignmentRepository != null && p.getAssignmentId() != null)
                ? assignmentRepository.findById(p.getAssignmentId()).orElse(null)
                : null;
        AttendanceLog attLog = (attendanceLogRepository != null && p.getAssignmentId() != null)
                ? attendanceLogRepository.findByShiftAssignment_AssignmentId(p.getAssignmentId()).orElse(null)
                : null;
        return mapToDto(p, assignment, attLog);
    }

    private PaymentResponseDto mapToDto(Payment p, ShiftAssignment assignment, AttendanceLog attLog) {
        Shift shift = (shiftRepository != null && p.getShiftId() != null)
                ? shiftRepository.findById(p.getShiftId()).orElse(null)
                : (assignment != null ? assignment.getShift() : null);
        Event event = (eventRepository != null && p.getEventId() != null)
                ? eventRepository.findById(p.getEventId()).orElse(null)
                : (shift != null ? shift.getEvent() : null);
        return mapToDto(p, shift, event, assignment, attLog);
    }

    private PaymentResponseDto mapToDto(Payment p, Shift shift, Event event, ShiftAssignment assignment, AttendanceLog attLog) {
        Worker w = p.getWorker();
        String bankCode = w != null ? w.getBankCode() : null;
        String bankAccountNumber = w != null ? w.getBankAccountNumber() : null;
        String bankAccountName = w != null ? w.getBankAccountName() : null;
        if ((bankAccountName == null || bankAccountName.isBlank()) && w != null && w.getUser() != null) {
            bankAccountName = w.getUser().getFullName();
        }
        String workerName = (w != null && w.getFullName() != null && !w.getFullName().isBlank())
                ? w.getFullName()
                : (w != null && w.getUser() != null ? w.getUser().getFullName() : "");
        BigDecimal agreed = p.getAgreedAmount() != null ? p.getAgreedAmount() : BigDecimal.ZERO;
        BigDecimal confirmedReceived = p.getConfirmedReceivedAmount() != null
                ? p.getConfirmedReceivedAmount()
                : BigDecimal.ZERO;
        BigDecimal remaining = p.getRemainingAmount() != null
                ? p.getRemainingAmount()
                : agreed.subtract(confirmedReceived).max(BigDecimal.ZERO);

        List<PaymentResponseDto.PaymentTransactionDto> txDtos = List.of();
        BigDecimal latestDeclaredAmount = p.getDeclaredAmount();
        if (paymentTransactionRepository != null && p.getPaymentId() != null) {
            List<PaymentTransaction> txs = paymentTransactionRepository
                    .findByPayment_PaymentIdOrderBySequenceNoAsc(p.getPaymentId());
            if (txs != null && !txs.isEmpty()) {
                txDtos = txs.stream()
                        .map(tx -> PaymentResponseDto.PaymentTransactionDto.builder()
                                .transactionId(tx.getTransactionId())
                                .sequenceNo(tx.getSequenceNo())
                                .declaredAmount(tx.getDeclaredAmount())
                                .paymentMethod(tx.getPaymentMethod())
                                .externalRef(tx.getExternalRef())
                                .paymentProofUrl(tx.getPaymentProofUrl())
                                .declaredAt(tx.getDeclaredAt())
                                .workerConfirmStatus(tx.getWorkerConfirmStatus())
                                .workerReceivedAmount(tx.getWorkerReceivedAmount())
                                .workerComment(tx.getWorkerComment())
                                .workerConfirmedAt(tx.getWorkerConfirmedAt())
                                .build())
                        .toList();
                BigDecimal lastTxAmt = txs.get(txs.size() - 1).getDeclaredAmount();
                if (lastTxAmt != null) {
                    latestDeclaredAmount = lastTxAmt;
                }
            }
        }

        BigDecimal qrAmount = remaining.compareTo(BigDecimal.ZERO) > 0
                ? remaining
                : (p.getDeclaredAmount() != null ? p.getDeclaredAmount() : p.getAgreedAmount());
        String workerVietQrUrl = VietQrUtil.buildVietQrUrl(bankCode, bankAccountNumber, bankAccountName, qrAmount);

        UUID disputeId = null;
        String disputeStatus = null;
        String disputeOutcome = null;
        String disputeRationale = null;
        String disputeResolution = null;
        Instant disputeResolvedAt = null;

        if (disputeRepository != null && p.getAssignmentId() != null) {
            List<Dispute> disputes = disputeRepository.findByAssignmentIdOrderByCreatedAtDesc(p.getAssignmentId());
            if (disputes != null && !disputes.isEmpty()) {
                Dispute d = disputes.get(0);
                disputeId = d.getDisputeId();
                disputeStatus = d.getStatus() != null ? d.getStatus().name() : null;
                DisputeOutcome effective = (d.getFinalOutcome() != null && d.getFinalOutcome() != DisputeOutcome.UPHOLD)
                        ? d.getFinalOutcome()
                        : d.getOutcome();
                disputeOutcome = effective != null ? effective.name() : null;
                disputeRationale = d.getFinalDecisionRationale() != null
                        ? d.getFinalDecisionRationale()
                        : d.getDecisionRationale();
                disputeResolution = d.getResolution();
                disputeResolvedAt = d.getFinalDecidedAt() != null ? d.getFinalDecidedAt() : d.getResolvedAt();
            }
        }

        String maskedBankAccount = w != null
                ? w.getBankAccountNumberMasked()
                : com.cani.security.crypto.AesGcmCryptoUtil.mask(bankAccountNumber);

        return PaymentResponseDto.builder()
                .paymentId(p.getPaymentId())
                .eventId(p.getEventId())
                .eventName(event != null ? event.getName() : null)
                .shiftId(p.getShiftId())
                .jobType(shift != null ? shift.getJobType() : null)
                .shiftStartTime(shift != null ? shift.getStartTime() : null)
                .shiftEndTime(shift != null ? shift.getEndTime() : null)
                .assignmentId(p.getAssignmentId())
                .assignmentStatus(assignment != null && assignment.getStatus() != null
                        ? assignment.getStatus().name() : null)
                .checkinTime(attLog != null ? attLog.getCheckinTime() : null)
                .checkoutTime(attLog != null ? attLog.getCheckoutTime() : null)
                .eoConfirmed(assignment != null ? assignment.getEoConfirmed() : null)
                .eoId(p.getEventOrganizer() != null ? p.getEventOrganizer().getEoId() : null)
                .eoCompanyName(p.getEventOrganizer() != null ? p.getEventOrganizer().getCompanyName() : "")
                .workerId(w != null ? w.getWorkerId() : null)
                .workerName(workerName)
                .workerCccd(w != null ? w.getCccdNumber() : null)
                .agreedAmount(p.getAgreedAmount())
                .declaredAmount(p.getDeclaredAmount())
                .confirmedReceivedAmount(confirmedReceived)
                .remainingAmount(remaining)
                .latestDeclaredAmount(latestDeclaredAmount)
                .status(p.getStatus())
                .paymentMethod(p.getPaymentMethod())
                .declaredAt(p.getDeclaredAt())
                .externalRef(p.getExternalRef())
                .paymentProofUrl(p.getPaymentProofUrl())
                .workerConfirmedAt(p.getWorkerConfirmedAt())
                .workerConfirmStatus(p.getWorkerConfirmStatus())
                .workerComment(p.getWorkerComment())
                .createdAt(p.getCreatedAt())
                .bankCode(bankCode)
                .bankAccountNumber(bankAccountNumber)
                .bankAccountNumberMasked(maskedBankAccount)
                .bankAccountName(bankAccountName)
                .workerVietQrUrl(workerVietQrUrl)
                .disputeId(disputeId)
                .disputeStatus(disputeStatus)
                .disputeOutcome(disputeOutcome)
                .disputeRationale(disputeRationale)
                .disputeResolution(disputeResolution)
                .disputeResolvedAt(disputeResolvedAt)
                .transactions(txDtos)
                .build();
    }

    /**
     * UC-87 / DBR-13: Quét các khoản thanh toán chưa khai báo quá 7 ngày sau khi ca kết thúc -> UNVERIFIED.
     */
    @Scheduled(cron = "${cani.payment.unverified-cron:0 30 * * * *}")
    @Transactional
    public int markOverduePaymentsUnverified() {
        return markOverduePaymentsUnverifiedAt(Instant.now());
    }

    @Transactional
    public int markOverduePaymentsUnverifiedAt(Instant now) {
        if (shiftRepository == null) {
            return 0;
        }
        Instant effectiveNow = now != null ? now : Instant.now();
        Instant cutoff = effectiveNow.minus(UNVERIFIED_OVERDUE_DAYS, ChronoUnit.DAYS);

        List<Payment> undeclaredPayments = paymentRepository.findByStatus(PaymentStatus.NOT_DECLARED);
        if (undeclaredPayments == null || undeclaredPayments.isEmpty()) {
            return 0;
        }

        Set<UUID> shiftIds = undeclaredPayments.stream()
                .map(Payment::getShiftId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, Shift> shiftsById = shiftIds.isEmpty()
                ? Map.of()
                : shiftRepository.findAllById(shiftIds).stream()
                        .filter(s -> s.getShiftId() != null)
                        .collect(Collectors.toMap(Shift::getShiftId, s -> s, (a, b) -> a));

        Set<UUID> assignmentIds = undeclaredPayments.stream()
                .map(Payment::getAssignmentId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, ShiftAssignment> assignmentsById = new HashMap<>();
        if (assignmentRepository != null && !assignmentIds.isEmpty()) {
            List<ShiftAssignment> loadedAssignments = assignmentRepository.findAllById(assignmentIds);
            if (loadedAssignments != null) {
                loadedAssignments.forEach(a -> {
                    if (a != null && a.getAssignmentId() != null) {
                        assignmentsById.put(a.getAssignmentId(), a);
                    }
                });
            }
        }
        Map<UUID, AttendanceLog> attendanceByAssignmentId = new HashMap<>();
        if (attendanceLogRepository != null && !assignmentIds.isEmpty()) {
            List<AttendanceLog> loadedLogs = attendanceLogRepository.findByShiftAssignment_AssignmentIdIn(assignmentIds);
            if (loadedLogs != null) {
                loadedLogs.forEach(al -> {
                    if (al != null && al.getShiftAssignment() != null
                            && al.getShiftAssignment().getAssignmentId() != null) {
                        attendanceByAssignmentId.putIfAbsent(al.getShiftAssignment().getAssignmentId(), al);
                    }
                });
            }
        }

        int updatedCount = 0;
        for (Payment p : undeclaredPayments) {
            Shift shift = p.getShiftId() != null ? shiftsById.get(p.getShiftId()) : null;
            if (shift == null || shift.getEndTime() == null || shift.getEndTime().isAfter(cutoff)) {
                continue;
            }
            if (p.getAgreedAmount() == null || p.getAgreedAmount().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            ShiftAssignment assignment = p.getAssignmentId() != null
                    ? assignmentsById.get(p.getAssignmentId())
                    : null;
            if (assignment == null || !isAttendedStatus(assignment.getStatus())) {
                continue;
            }
            if (attendanceLogRepository != null) {
                AttendanceLog attLog = attendanceByAssignmentId.get(p.getAssignmentId());
                if (attLog == null || attLog.getCheckinTime() == null) {
                    continue;
                }
            }
            if (disputeRepository != null && p.getAssignmentId() != null
                    && disputeRepository.existsByAssignmentIdAndStatusIn(
                            p.getAssignmentId(),
                            List.of(DisputeStatus.OPEN, DisputeStatus.INVESTIGATING, DisputeStatus.ESCALATED))) {
                continue;
            }
            p.setStatus(PaymentStatus.UNVERIFIED);
            paymentRepository.save(p);
            updatedCount++;

            if (auditLogService != null) {
                auditLogService.logAction(AuditLog.builder()
                        .action("PAYMENT_MARKED_UNVERIFIED")
                        .entityType("PAYMENT")
                        .entityId(p.getPaymentId())
                        .oldValues("{\"status\":\"NOT_DECLARED\"}")
                        .newValues("{\"status\":\"UNVERIFIED\",\"reason\":\"OVERDUE_7_DAYS\"}")
                        .build());
            }
            if (notificationService != null && p.getEventOrganizer() != null
                    && p.getEventOrganizer().getUser() != null
                    && p.getEventOrganizer().getUser().getUserId() != null) {
                try {
                    notificationService.createAndSend(
                            p.getEventOrganizer().getUser().getUserId(),
                            "Khoản thanh toán quá hạn 7 ngày chưa khai báo",
                            "Ca làm việc đã kết thúc quá 7 ngày nhưng bạn chưa khai báo thanh toán. Trạng thái đã chuyển sang Chưa xác minh (UNVERIFIED).",
                            NotificationType.PAYMENT,
                            "ASSIGNMENT",
                            p.getAssignmentId(),
                            Map.of("paymentId", String.valueOf(p.getPaymentId()), "type", "PAYMENT_UNVERIFIED")
                    );
                } catch (Exception ex) {
                    log.warn("Không thể gửi cảnh báo UNVERIFIED cho EO: {}", ex.getMessage());
                }
            }
        }
        if (updatedCount > 0) {
            log.info("DirectPaymentOverdueJob: Đã chuyển {} khoản NOT_DECLARED quá 7 ngày sang UNVERIFIED.", updatedCount);
        }
        return updatedCount;
    }

    private void validateCanDeclarePayment(Payment payment) {
        PaymentStatus status = payment.getStatus();
        if (status == PaymentStatus.CONFIRMED_FULL) {
            throw new com.cani.exception.BadRequestException(
                    "Khoản thanh toán này đã được xác nhận nhận đủ (CONFIRMED_FULL), không thể khai báo lại.");
        }
        if (disputeRepository != null && payment.getAssignmentId() != null) {
            boolean hasActiveDispute = disputeRepository.existsByAssignmentIdAndStatusIn(
                    payment.getAssignmentId(),
                    List.of(DisputeStatus.OPEN, DisputeStatus.INVESTIGATING, DisputeStatus.ESCALATED));
            if (hasActiveDispute) {
                throw new com.cani.exception.BadRequestException(
                        "Khoản thanh toán đang có tranh chấp chưa phân xử xong, không thể khai báo đè.");
            }
        }
        if (status == PaymentStatus.DISPUTED) {
            if (disputeRepository != null && payment.getAssignmentId() != null) {
                List<Dispute> disputes = disputeRepository.findByAssignmentIdOrderByCreatedAtDesc(payment.getAssignmentId());
                if (disputes != null && !disputes.isEmpty()) {
                    Dispute latest = disputes.get(0);
                    if (latest.getStatus() == DisputeStatus.OPEN
                            || latest.getStatus() == DisputeStatus.INVESTIGATING
                            || latest.getStatus() == DisputeStatus.ESCALATED) {
                        throw new com.cani.exception.BadRequestException(
                                "Khoản thanh toán đang có tranh chấp chưa phân xử xong, không thể khai báo đè.");
                    }
                    DisputeOutcome effective = latest.getFinalOutcome() != null && latest.getFinalOutcome() != DisputeOutcome.UPHOLD
                            ? latest.getFinalOutcome()
                            : latest.getOutcome();
                    if (effective != DisputeOutcome.EO_FAULT) {
                        throw new com.cani.exception.BadRequestException(
                                "Tranh chấp thanh toán không có kết luận lỗi thuộc về Ban tổ chức nên không mở trả lương bổ sung.");
                    }
                    return;
                }
            }
            throw new com.cani.exception.BadRequestException(
                    "Khoản thanh toán đang ở trạng thái DISPUTED, cần phân xử hoàn tất trước khi khai báo bổ sung.");
        }
    }

    private Payment createInitialPaymentSafely(ShiftAssignment assignment, UUID assignmentId) {
        try {
            return createInitialPayment(assignment);
        } catch (DataIntegrityViolationException ex) {
            return paymentRepository.findByAssignmentId(assignmentId).orElseThrow(() -> ex);
        }
    }

    private java.util.Optional<Payment> findPaymentForUpdate(UUID assignmentId) {
        return paymentRepository.findByAssignmentIdForUpdate(assignmentId);
    }

    private WorkerConfirmStatus parseWorkerConfirmStatus(String raw) {
        String rawStatus = raw != null ? raw.trim().toUpperCase() : "";
        if ("RECEIVED_FULL".equals(rawStatus) || "CONFIRMED_FULL".equals(rawStatus)) {
            return WorkerConfirmStatus.RECEIVED_FULL;
        }
        if ("RECEIVED_PARTIAL".equals(rawStatus) || "CONFIRMED_PARTIAL".equals(rawStatus)) {
            return WorkerConfirmStatus.RECEIVED_PARTIAL;
        }
        if ("NOT_RECEIVED".equals(rawStatus) || "DISPUTED".equals(rawStatus)) {
            return WorkerConfirmStatus.NOT_RECEIVED;
        }
        throw new com.cani.exception.BadRequestException("Trạng thái xác nhận thanh toán không hợp lệ.");
    }

    private BigDecimal recomputeConfirmedTotal(UUID paymentId, PaymentTransaction updatingTx, BigDecimal newAmount) {
        if (paymentTransactionRepository == null || paymentId == null) {
            return newAmount != null ? newAmount : BigDecimal.ZERO;
        }
        List<PaymentTransaction> allTxs = paymentTransactionRepository.findByPayment_PaymentIdOrderBySequenceNoAsc(paymentId);
        if (allTxs == null || allTxs.isEmpty()) {
            return newAmount != null ? newAmount : BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (PaymentTransaction tx : allTxs) {
            if (updatingTx != null && Objects.equals(tx.getTransactionId(), updatingTx.getTransactionId())) {
                sum = sum.add(newAmount != null ? newAmount : BigDecimal.ZERO);
            } else if (tx.getWorkerReceivedAmount() != null) {
                sum = sum.add(tx.getWorkerReceivedAmount());
            }
        }
        return sum;
    }
}
