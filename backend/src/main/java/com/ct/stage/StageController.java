package com.ct.stage;

import com.ct.stage.dto.StageResponse;
import com.ct.stage.dto.UpdateStageRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Stage tracker (roadmap F13). Stages appear once the project is started.
 */
@RestController
@RequestMapping("/projects/{projectId}/stages")
public class StageController {

    private final StageService stageService;

    public StageController(StageService stageService) {
        this.stageService = stageService;
    }

    @GetMapping
    @PreAuthorize("@access.can(#projectId, 'VIEW_PROJECT')")
    public List<StageResponse> list(@PathVariable @Positive Long projectId) {
        return stageService.list(projectId);
    }

    @PutMapping("/{stageId}")
    @PreAuthorize("@access.can(#projectId, 'UPDATE_STAGE')")
    public StageResponse update(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId,
                                @Valid @RequestBody UpdateStageRequest request) {
        return stageService.changeStatus(projectId, stageId, request.status());
    }
}
