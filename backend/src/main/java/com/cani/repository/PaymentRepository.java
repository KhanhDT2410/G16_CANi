package com.cani.repository;

import com.cani.entity.Payment;
import com.cani.entity.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findByEventId(UUID eventId);
    List<Payment> findByEventIdIn(Collection<UUID> eventIds);
    List<Payment> findByShiftId(UUID shiftId);
    Optional<Payment> findByAssignmentId(UUID assignmentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Payment p WHERE p.assignmentId = :assignmentId")
    Optional<Payment> findByAssignmentIdForUpdate(@Param("assignmentId") UUID assignmentId);
    List<Payment> findByAssignmentIdIn(Collection<UUID> assignmentIds);
    List<Payment> findByEventOrganizer_EoIdOrderByCreatedAtDesc(UUID eoId);
    List<Payment> findByWorker_WorkerIdOrderByCreatedAtDesc(UUID workerId);
    boolean existsByWorker_WorkerId(UUID workerId);
    boolean existsByPaymentProofUrlAndWorker_User_UserId(String paymentProofUrl, UUID userId);
    boolean existsByPaymentProofUrlAndEventOrganizer_User_UserId(String paymentProofUrl, UUID userId);

    List<Payment> findByCreatedAtBetween(Instant from, Instant to);
    Page<Payment> findByCreatedAtBetween(Instant from, Instant to, Pageable pageable);
    List<Payment> findByStatus(PaymentStatus status);
    List<Payment> findByStatusInAndCreatedAtBetween(Collection<PaymentStatus> statuses, Instant from, Instant to);
}

