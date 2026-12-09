package com.ct.stage;

import com.ct.project.ProjectType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StageTemplateRepository extends JpaRepository<StageTemplate, Long> {

    List<StageTemplate> findByProjectTypeOrderBySeqAsc(ProjectType projectType);
}
