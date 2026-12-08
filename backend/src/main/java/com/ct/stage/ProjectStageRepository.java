package com.ct.stage;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProjectStageRepository extends JpaRepository<ProjectStage, Long> {

    List<ProjectStage> findByProjectIdOrderBySeqAsc(Long projectId);

    Optional<ProjectStage> findByIdAndProjectId(Long id, Long projectId);

    /** A stage of this project, or STAGE_NOT_FOUND (also when it belongs to another project). */
    default ProjectStage getOrThrow(Long id, Long projectId) {
        return findByIdAndProjectId(id, projectId).orElseThrow(() -> new ApiException(ErrorCode.STAGE_NOT_FOUND));
    }
}
