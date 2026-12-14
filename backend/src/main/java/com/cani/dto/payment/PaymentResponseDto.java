package com.cani.dto.payment;

import com.cani.entity.enums.PaymentStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentResponseDto {

    private UUID paymentId;
    private UUID eventId;
    private String eventName;
    private UUID shiftId;
    private String jobType;
    private Instant shiftStartTime;
    private Instant shiftEndTime;
    private UUID assignmentId;
    private String assignmentStatus;
    private Instant checkinTime;
    private Instant checkoutTime;
    private Boolean eoConfirmed;
    private UUID eoId;
    private String eoCompanyName;
    private UUID workerId;
    private String workerName;
    private String workerCccd;
    private BigDecimal agreedAmount;
    private BigDecimal declaredAmount;
    private BigDecimal confirmedReceivedAmount;
    private BigDecimal remainingAmount;
    private BigDecimal latestDeclaredAmount;
    private PaymentStatus status;
    private String paymentMethod;
    private Instant declaredAt;
    private String externalRef;
    private String paymentProofUrl;
    private Instant workerConfirmedAt;
    private String workerConfirmStatus;
    private String workerComment;
    private Instant createdAt;

    // Thông tin tài khoản ngân hàng thụ hưởng & mã VietQR của Worker
    private String bankCode;
    private String bankAccountNumber;
    private String bankAccountNumberMasked;
    private String bankAccountName;
    private String workerVietQrUrl;

    // Thông tin Tranh chấp & Kết quả phân xử (SRS FE-09 ↔ FE-11: UC-87, UC-96, UC-100, UC-102)
    private UUID disputeId;
    private String disputeStatus;
    private String disputeOutcome;
    private String disputeRationale;
    private String disputeResolution;
    private Instant disputeResolvedAt;

    private List<PaymentTransactionDto> transactions;

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class PaymentTransactionDto {
        private UUID transactionId;
        private Integer sequenceNo;
        private BigDecimal declaredAmount;
        private String paymentMethod;
        private String externalRef;
        private String paymentProofUrl;
        private Instant declaredAt;
        private String workerConfirmStatus;
        private BigDecimal workerReceivedAmount;
        private String workerComment;
        private Instant workerConfirmedAt;
    }
}
