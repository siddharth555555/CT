package com.ct.milestone;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MilestoneRepository extends JpaRepository<Milestone, Long> {

    @EntityGraph(attributePaths = "stage")
    List<Milestone> findByProjectIdOrderByIdAsc(Long projectId);

    @EntityGraph(attributePaths = "stage")
    Optional<Milestone> findByIdAndProjectId(Long id, Long projectId);

    /** A milestone of this project, or MILESTONE_NOT_FOUND (also when it belongs to another project). */
    default Milestone getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId)
                .orElseThrow(() -> new ApiException(ErrorCode.MILESTONE_NOT_FOUND));
    }
}
