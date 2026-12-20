package com.cani.exception;

import com.cani.dto.response.ApiResponse;
import com.cani.dto.wagereview.AbnormalWageWarningDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AccountLockedException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handleAccountLockedException(
            AccountLockedException ex
    ) {
        Map<String, Object> details = new HashMap<>();
        details.put("code", "ACCOUNT_LOCKED");
        details.put("email", ex.getEmail());
        details.put("role", ex.getRole());
        details.put("status", ex.getStatusName());
        details.put("lockReason", ex.getLockReason());
        details.put("appealToken", ex.getAppealToken());

        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(
                        ApiResponse.<Map<String, Object>>builder()
                                .success(false)
                                .message(ex.getMessage())
                                .data(details)
                                .timestamp(LocalDateTime.now())
                                .build()
                );
    }

    @ExceptionHandler(AbnormalWageConfirmationException.class)
    public ResponseEntity<ApiResponse<AbnormalWageWarningDto>> handleAbnormalWageConfirmation(
            AbnormalWageConfirmationException ex
    ) {
        return ResponseEntity
                .status(ex.getStatus())
                .body(
                        ApiResponse.<AbnormalWageWarningDto>builder()
                                .success(false)
                                .message(ex.getMessage())
                                .data(ex.getWarningData())
                                .timestamp(LocalDateTime.now())
                                .build()
                );
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiResponse<Object>> handleAppException(AppException ex) {
        return ResponseEntity
                .status(ex.getStatus())
                .body(ApiResponse.error(ex.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidationExceptions(
            MethodArgumentNotValidException ex
    ) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach((error) -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(
                        ApiResponse.<Map<String, String>>builder()
                                .success(false)
                                .message("Dữ liệu đầu vào không hợp lệ")
                                .data(errors)
                                .build()
                );
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Object>> handleMaxUploadSizeExceeded(
            MaxUploadSizeExceededException ex
    ) {
        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(
                        "Dung lượng tệp tải lên vượt quá giới hạn cho phép (tối đa 5MB)."
                ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex
    ) {
        log.warn("Malformed JSON or invalid parameter format: {}", ex.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(
                        "Dữ liệu gửi lên không đúng định dạng (ví dụ: ID phải là chuỗi UUID chuẩn)."
                ));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Object>> handleMethodArgumentTypeMismatch(
            MethodArgumentTypeMismatchException ex
    ) {
        log.warn("Type mismatch on request parameter: {}", ex.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Tham số yêu cầu không đúng kiểu dữ liệu (UUID)."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Object>> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("Bạn không có quyền truy cập tài nguyên này"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Object>> handleDataIntegrityViolation(
            DataIntegrityViolationException ex
    ) {
        log.warn("Database constraint violation: {}", ex.getMessage());
        String rawMsg = ex.getMessage() != null ? ex.getMessage().toLowerCase() : "";
        Throwable rootCause = ex.getRootCause();
        if (rootCause != null && rootCause.getMessage() != null) {
            rawMsg += " " + rootCause.getMessage().toLowerCase();
        }

        String friendlyMessage;
        if (rawMsg.contains("users_phone_key") || rawMsg.contains("phone")) {
            friendlyMessage = "Số điện thoại này đã được sử dụng bởi một tài khoản khác trong hệ thống. "
                    + "Vui lòng sử dụng số điện thoại khác.";
        } else if (rawMsg.contains("users_email_key") || rawMsg.contains("email")) {
            friendlyMessage = "Địa chỉ email này đã được sử dụng bởi một tài khoản khác trong hệ thống.";
        } else if (rawMsg.contains("users_username_key") || rawMsg.contains("username")) {
            friendlyMessage = "Tên tài khoản này đã tồn tại trong hệ thống. Vui lòng chọn tên khác.";
        } else {
            friendlyMessage = "Dữ liệu gửi lên vi phạm ràng buộc toàn vẹn của hệ thống "
                    + "(có thể bị trùng hoặc không hợp lệ). Vui lòng kiểm tra lại.";
        }

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(friendlyMessage));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handleGenericException(Exception ex) {
        log.error("Unhandled exception occurred: ", ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Đã xảy ra lỗi hệ thống. Vui lòng thử lại sau."));
    }
}
