package com.cani.dto.payment;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ConfirmPaymentRequestDto {

    /**
     * RECEIVED_FULL, RECEIVED_PARTIAL, NOT_RECEIVED
     */
    @NotBlank(message = "Trạng thái xác nhận không được để trống")
    private String confirmStatus;

    private String comment;

    /**
     * Số tiền thực nhận do Worker nhập khi xác nhận RECEIVED_PARTIAL (hoặc tùy chọn khi RECEIVED_FULL).
     */
    @DecimalMin(value = "0.0", inclusive = false, message = "Số tiền thực nhận phải lớn hơn 0")
    private BigDecimal receivedAmount;
}
