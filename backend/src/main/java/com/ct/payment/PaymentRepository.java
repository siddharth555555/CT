package com.ct.payment;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface PaymentRepository extends JpaRepository<Payment, Long>, JpaSpecificationExecutor<Payment> {

    /** Newest first. */
    List<Payment> findByProjectIdOrderByPaidOnDescIdDesc(Long projectId);

    List<Payment> findByProjectIdAndPaidOnOrderByIdAsc(Long projectId, LocalDate paidOn);

    List<Payment> findByOrderIdOrderByPaidOnAscIdAsc(Long orderId);

    List<Payment> findByMilestoneIdOrderByPaidOnAscIdAsc(Long milestoneId);

    /** Payments on these orders, oldest first (dealer accounts, statements, lump sums). */
    @EntityGraph(attributePaths = {"order", "project"})
    List<Payment> findByOrderIdInOrderByPaidOnAscIdAsc(Collection<Long> orderIds);
}
