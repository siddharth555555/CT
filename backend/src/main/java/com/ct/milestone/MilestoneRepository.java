package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MilestoneRepository extends JpaRepository<Milestone, Long> {

    @EntityGraph(attributePaths = {"stage", "payee"})
    List<Milestone> findByProjectIdOrderByIdAsc(Long projectId);

    @EntityGraph(attributePaths = {"stage", "payee"})
    Optional<Milestone> findByIdAndProjectId(Long id, Long projectId);

    /** Used before removing a stage from the plan. */
    boolean existsByStageId(Long stageId);

    /** A milestone of this project, or MILESTONE_NOT_FOUND (also when it belongs to another project). */
    default Milestone getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.MILESTONE_NOT_FOUND));
    }
}
