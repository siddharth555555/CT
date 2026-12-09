package com.ct.agreement;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface AgreementRepository extends JpaRepository<Agreement, Long>, JpaSpecificationExecutor<Agreement> {

    /** Filtered lists load the party in the same query. */
    @Override
    @EntityGraph(attributePaths = "partyUser")
    Page<Agreement> findAll(Specification<Agreement> spec, Pageable pageable);

    @EntityGraph(attributePaths = "partyUser")
    Optional<Agreement> findByIdAndProjectId(Long id, Long projectId);

    /** An agreement of this project, or AGREEMENT_NOT_FOUND (also when it belongs to another project). */
    default Agreement getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId).orElseThrow(() -> new ApiException(ErrorCode.AGREEMENT_NOT_FOUND));
    }
}
