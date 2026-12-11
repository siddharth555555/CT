package com.ct.stage;

import com.ct.stage.dto.StagePlanRequest;
import com.ct.stage.dto.StageRequest;
import com.ct.stage.dto.StageResponse;
import com.ct.stage.dto.StageTemplateSummary;
import com.ct.stage.dto.TemplateNameRequest;
import com.ct.stage.dto.UpdateStageRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Stage tracker (roadmap F13). The plan exists from project creation; the owner or site lead fits it to
 * the job (add, edit, skip, restore, reorder).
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

    /** Adds a stage of the site's own; owner or site lead. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse add(@PathVariable @Positive Long projectId, @Valid @RequestBody StageRequest request) {
        return stageService.add(projectId, request);
    }

    /** Saves this site's plan as one of the caller's templates; owner or site lead. */
    @PostMapping("/save-as-template")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageTemplateSummary saveAsTemplate(@PathVariable @Positive Long projectId,
                                               @Valid @RequestBody TemplateNameRequest request) {
        return stageService.saveAsTemplate(projectId, request.name());
    }

    /** Name, role, sign-off role and wait days; owner or site lead. */
    @PutMapping("/{stageId}/details")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse edit(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId,
                              @Valid @RequestBody StageRequest request) {
        return stageService.edit(projectId, stageId, request);
    }

    /** Removes a stage from this site's plan by marking it SKIPPED; nothing is deleted. */
    @DeleteMapping("/{stageId}")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse skip(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId) {
        return stageService.skip(projectId, stageId);
    }

    @PostMapping("/{stageId}/restore")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse restore(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId) {
        return stageService.restore(projectId, stageId);
    }

    @PostMapping("/{stageId}/move-up")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse moveUp(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId) {
        return stageService.move(projectId, stageId, true);
    }

    @PostMapping("/{stageId}/move-down")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse moveDown(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId) {
        return stageService.move(projectId, stageId, false);
    }

    @PutMapping("/{stageId}/plan")
    @PreAuthorize("@access.can(#projectId, 'EDIT_PROJECT')")
    public StageResponse plan(@PathVariable @Positive Long projectId, @PathVariable @Positive Long stageId,
                              @Valid @RequestBody StagePlanRequest request) {
        return stageService.plan(projectId, stageId, request);
    }
}
