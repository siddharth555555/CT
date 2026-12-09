package com.ct.stage;

import com.ct.stage.dto.StagePlanRequest;
import com.ct.stage.dto.StageResponse;
import com.ct.stage.dto.UpdateStageRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Stage tracker (roadmap F13). The plan exists from project creation.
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

    /** Status change; the caller must be OWNER or the stage's own role. */
    @PutMapping("/{stageId}")
    @PreAuthorize("@access.can(#projectId, 'UPDATE_STAGE')")
    public StageResponse update(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId,
                                @Valid @RequestBody UpdateStageRequest request) {
        return stageService.changeStatus(projectId, stageId, request.status());
    }

    /** Sign-off; the caller's role must be the stage's sign-off role. */
    @PostMapping("/{stageId}/sign-off")
    @PreAuthorize("@access.can(#projectId, 'SIGN_OFF')")
    public StageResponse signOff(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId) {
        return stageService.signOff(projectId, stageId);
    }

    @PutMapping("/{stageId}/plan")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse plan(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId,
                              @Valid @RequestBody StagePlanRequest request) {
        return stageService.plan(projectId, stageId, request);
    }
}
