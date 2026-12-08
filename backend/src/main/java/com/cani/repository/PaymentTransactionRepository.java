package com.cani.repository;

import com.cani.entity.PaymentTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {
    List<PaymentTransaction> findByPayment_PaymentIdOrderBySequenceNoAsc(UUID paymentId);

    Optional<PaymentTransaction> findTopByPayment_PaymentIdOrderBySequenceNoDesc(UUID paymentId);
}
