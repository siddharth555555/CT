package com.ct.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentAckRepository extends JpaRepository<PaymentAck, Long> {

    Optional<PaymentAck> findByPaymentId(Long paymentId);

    @Query("select a from PaymentAck a where a.payment.id in :paymentIds")
    List<PaymentAck> findByPaymentIds(Collection<Long> paymentIds);
}
