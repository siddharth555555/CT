package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.Optional;

public interface MilestoneRepository extends JpaRepository<Milestone, Long>, JpaSpecificationExecutor<Milestone> {

    /** Filtered lists load stage and payee in the same query. */
    @Override
    @EntityGraph(attributePaths = {"stage", "payee"})
    Page<Milestone> findAll(Specification<Milestone> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"stage", "payee"})
    Optional<Milestone> findByIdAndProjectId(Long id, Long projectId);

    /** Used before removing a stage from the plan. */
    boolean existsByStageId(Long stageId);

    /** Used before skipping a stage: a declined or withdrawn term doesn't hold it. */
    boolean existsByStageIdAndStatusNotIn(Long stageId, Collection<MilestoneStatus> statuses);

    /** A milestone of this project, or MILESTONE_NOT_FOUND (also when it belongs to another project). */
    default Milestone getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.MILESTONE_NOT_FOUND));
    }
}
