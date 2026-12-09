package com.ct.terms;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TermsRoundRepository extends JpaRepository<TermsRound, Long> {

    /** A milestone's rounds, first to last. */
    @EntityGraph(attributePaths = "stage")
    List<TermsRound> findByMilestoneIdOrderByRoundNoAsc(Long milestoneId);

    /** An agreement's rounds, first to last. */
    List<TermsRound> findByAgreementIdOrderByRoundNoAsc(Long agreementId);
}
