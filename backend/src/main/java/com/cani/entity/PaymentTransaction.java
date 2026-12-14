package com.cani.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Giao dịch từng đợt khai báo thanh toán trực tiếp giữa EO và Worker.
 * EO có thể cập nhật đợt đang chờ xác nhận và mở đợt mới khi trả bổ sung.
 */
@Entity
@Table(
    name = "payment_transactions",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_payment_transactions_seq", columnNames = {"payment_id", "sequence_no"})
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLRestriction("superseded_at IS NULL")
public class PaymentTransaction {

    @Column(name = "superseded_at")
    private Instant supersededAt;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID transactionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;

    @Column(name = "assignment_id")
    private UUID assignmentId;

    @Column(name = "sequence_no", nullable = false)
    private Integer sequenceNo;

    @Column(name = "declared_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal declaredAmount;

    @Column(name = "payment_method", nullable = false, length = 50)
    private String paymentMethod;

    @Column(name = "external_ref", length = 255)
    private String externalRef;

    @Column(name = "payment_proof_url", columnDefinition = "TEXT")
    private String paymentProofUrl;

    @Column(name = "declared_by")
    private UUID declaredBy;

    @Column(name = "declared_at", nullable = false)
    private Instant declaredAt;

    @Column(name = "worker_confirm_status", length = 50)
    private String workerConfirmStatus;

    @Column(name = "worker_received_amount", precision = 15, scale = 2)
    private BigDecimal workerReceivedAmount;

    @Column(name = "worker_comment", columnDefinition = "TEXT")
    private String workerComment;

    @Column(name = "worker_confirmed_by")
    private UUID workerConfirmedBy;

    @Column(name = "worker_confirmed_at")
    private Instant workerConfirmedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;
}
