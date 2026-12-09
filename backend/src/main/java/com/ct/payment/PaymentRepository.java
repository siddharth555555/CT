package com.ct.payment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    /** Newest first. */
    List<Payment> findByProjectIdOrderByPaidOnDescIdDesc(Long projectId);

    List<Payment> findByOrderIdOrderByPaidOnAscIdAsc(Long orderId);

    List<Payment> findByMilestoneIdOrderByPaidOnAscIdAsc(Long milestoneId);
}
