package com.ct.stage;

import com.ct.common.Dates;
import com.ct.config.ConfigService;
import com.ct.project.Project;
import com.ct.project.ProjectRepository;
import com.ct.stage.dto.StageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * A project's stages. Created once when the project starts; after that only their status changes.
 */
@Service
public class StageService {

    private final ProjectStageRepository stages;
    private final ProjectRepository projects;
    private final ConfigService configService;

    public StageService(ProjectStageRepository stages, ProjectRepository projects, ConfigService configService) {
        this.stages = stages;
        this.projects = projects;
        this.configService = configService;
    }

    /** Creates the stages for the project's type, in template order (config key stages.&lt;TYPE&gt;). */
    @Transactional
    public void createFromTemplate(Project project) {
        List<String> codes = configService.stagesFor(project.getProjectType());
        for (int i = 0; i < codes.size(); i++) {
            stages.save(new ProjectStage(project, codes.get(i), i + 1));
        }
    }

    /** Stages in order; empty until the project is started. */
    @Transactional(readOnly = true)
    public List<StageResponse> list(Long projectId) {
        return stages.findByProjectIdOrderBySeqAsc(projectId).stream().map(StageResponse::from).toList();
    }

    /** Changes a stage's status. Only while the project is ACTIVE. */
    @Transactional
    public StageResponse changeStatus(Long projectId, Long stageId, StageStatus status) {
        projects.getOrThrow(projectId).requireActive();
        ProjectStage stage = stages.getOrThrow(stageId, projectId);
        stage.changeStatus(status, Dates.today());
        stages.flush();
        return StageResponse.from(stage);
    }
}
