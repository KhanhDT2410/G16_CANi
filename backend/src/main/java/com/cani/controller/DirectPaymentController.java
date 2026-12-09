package com.cani.controller;

import com.cani.dto.payment.ConfirmPaymentRequestDto;
import com.cani.dto.payment.DeclarePaymentRequestDto;
import com.cani.dto.payment.PaymentResponseDto;
import com.cani.dto.response.ApiResponse;
import com.cani.entity.EventOrganizer;
import com.cani.entity.Worker;
import com.cani.repository.EventOrganizerRepository;
import com.cani.repository.WorkerRepository;
import com.cani.security.SecurityUtils;
import com.cani.service.DirectPaymentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class DirectPaymentController {

    private final DirectPaymentService directPaymentService;
    private final EventOrganizerRepository eventOrganizerRepository;
    private final WorkerRepository workerRepository;

    /**
     * EO tải lên ảnh chứng từ thanh toán (Private Bucket)
     * POST /api/v1/payments/eo/upload-proof
     */
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @PostMapping(value = "/eo/upload-proof", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<java.util.Map<String, String>>> uploadPaymentProof(
            @RequestParam("file") org.springframework.web.multipart.MultipartFile file,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        String url = directPaymentService.uploadPaymentProof(userId, file);
        return ResponseEntity.ok(ApiResponse.ok(java.util.Map.of("url", url), "Tải chứng từ thanh toán thành công"));
    }

    @GetMapping("/proofs/{filename:.+}")
    public ResponseEntity<org.springframework.core.io.Resource> getPaymentProofLocal(
            @PathVariable("filename") String filename) {
        org.springframework.core.io.Resource resource = directPaymentService.loadPaymentProof(filename);
        String lower = filename.toLowerCase();
        org.springframework.http.MediaType mediaType = org.springframework.http.MediaType.IMAGE_JPEG;
        if (lower.endsWith(".png")) mediaType = org.springframework.http.MediaType.IMAGE_PNG;
        else if (lower.endsWith(".webp")) mediaType = org.springframework.http.MediaType.parseMediaType("image/webp");
        else if (lower.endsWith(".gif")) mediaType = org.springframework.http.MediaType.IMAGE_GIF;
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + resource.getFilename() + "\"")
                .body(resource);
    }

    /**
     * EO khai báo thanh toán trực tiếp cho Worker (Mục 11 SRS)
     */
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @PostMapping("/eo/declare")
    public ResponseEntity<ApiResponse<PaymentResponseDto>> declarePayment(
            @Valid @RequestBody DeclarePaymentRequestDto request,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Tài khoản chưa đăng ký hồ sơ Nhà tổ chức sự kiện (EO)"
                ));

        PaymentResponseDto response = directPaymentService.declarePayment(eo.getEoId(), request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Khai báo thanh toán thành công, đang chờ Worker xác nhận"
                )
        );
    }

    /**
     * Worker xác nhận tình trạng nhận tiền công trực tiếp (Mục 12 SRS)
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @PostMapping("/worker/confirm/{assignmentId}")
    public ResponseEntity<ApiResponse<PaymentResponseDto>> confirmPayment(
            @PathVariable UUID assignmentId,
            @Valid @RequestBody ConfirmPaymentRequestDto request,
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        Worker worker = workerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Tài khoản chưa đăng ký hồ sơ Worker"
                ));

        PaymentResponseDto response =
                directPaymentService.confirmPayment(worker.getWorkerId(), assignmentId, request);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        response,
                        "Xác nhận trạng thái nhận tiền thành công"
                )
        );
    }

    /**
     * Lấy toàn bộ danh sách khoản thanh toán của Nhà tổ chức (Dành cho màn Khai báo lương EO)
     */
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @GetMapping("/eo/history")
    public ResponseEntity<ApiResponse<List<PaymentResponseDto>>> getEoPaymentHistory(
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Tài khoản chưa đăng ký hồ sơ Nhà tổ chức sự kiện (EO)"
                ));

        List<PaymentResponseDto> payments = directPaymentService.getPaymentsByEo(eo.getEoId());

        return ResponseEntity.ok(
                ApiResponse.ok(
                        payments,
                        "Lấy danh sách quyết toán thù lao của EO thành công"
                )
        );
    }

    /**
     * Lấy danh sách thanh toán theo Ca làm việc (Dành cho EO)
     */
    @PreAuthorize("hasAnyRole('EVENT_ORGANIZER', 'ADMIN')")
    @GetMapping("/shifts/{shiftId}")
    public ResponseEntity<ApiResponse<List<PaymentResponseDto>>> getShiftPayments(
            @PathVariable UUID shiftId,
            Authentication authentication) {
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        UUID callerEoId = null;

        if (!isAdmin) {
            UUID userId = SecurityUtils.getCurrentUserId(authentication);
            EventOrganizer eo = eventOrganizerRepository.findByUser_UserId(userId)
                    .orElseThrow(() -> new IllegalStateException(
                            "Tài khoản chưa đăng ký hồ sơ Nhà tổ chức sự kiện (EO)"
                    ));
            callerEoId = eo.getEoId();
        }

        List<PaymentResponseDto> payments =
                directPaymentService.getPaymentsByShift(shiftId, callerEoId, isAdmin);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        payments,
                        "Lấy danh sách thanh toán của ca thành công"
                )
        );
    }

    /**
     * Lấy danh sách lịch sử thanh toán của Worker
     */
    @PreAuthorize("hasAnyRole('WORKER', 'ADMIN')")
    @GetMapping("/worker/history")
    public ResponseEntity<ApiResponse<List<PaymentResponseDto>>> getWorkerPaymentHistory(
            Authentication authentication) {
        UUID userId = SecurityUtils.getCurrentUserId(authentication);
        Worker worker = workerRepository.findByUser_UserId(userId)
                .orElseThrow(() -> new IllegalStateException(
                        "Tài khoản chưa đăng ký hồ sơ Worker"
                ));

        List<PaymentResponseDto> payments =
                directPaymentService.getPaymentsByWorker(worker.getWorkerId());

        return ResponseEntity.ok(
                ApiResponse.ok(
                        payments,
                        "Lấy lịch sử thanh toán thành công"
                )
        );
    }

    /**
     * Xem trạng thái thanh toán của một Assignment
     */
    @PreAuthorize("hasAnyRole('WORKER', 'EVENT_ORGANIZER', 'ADMIN')")
    @GetMapping("/assignments/{assignmentId}")
    public ResponseEntity<ApiResponse<PaymentResponseDto>> getAssignmentPayment(
            @PathVariable UUID assignmentId,
            Authentication authentication) {
        boolean isAdmin = SecurityUtils.isAdmin(authentication);
        UUID callerId = isAdmin ? null : SecurityUtils.getCurrentUserId(authentication);

        PaymentResponseDto payment =
                directPaymentService.getPaymentByAssignment(assignmentId, callerId, isAdmin);

        return ResponseEntity.ok(
                ApiResponse.ok(
                        payment,
                        "Lấy thông tin thanh toán thành công"
                )
        );
    }
}
