package com.ct.project;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    /** Loads a project or throws PROJECT_NOT_FOUND. */
    default Project getOrThrow(Long id) {
        return findById(id).orElseThrow(() -> new ApiException(ErrorCode.PROJECT_NOT_FOUND));
    }
}
