package com.ct.stage;

import com.ct.stage.dto.StageTemplateSummary;
import com.ct.stage.dto.TemplateNameRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The logged-in user's own stage plan templates. They are saved from a site's Stages tab
 * ({@code POST /projects/{id}/stages/save-as-template}) and picked when setting up a new site. Each user
 * sees only their own.
 */
@RestController
@RequestMapping("/me/stage-templates")
public class StageTemplateController {

    private final StageService stageService;

    public StageTemplateController(StageService stageService) {
        this.stageService = stageService;
    }

    @GetMapping
    public List<StageTemplateSummary> list() {
        return stageService.myTemplates();
    }

    @PutMapping("/{name}")
    public StageTemplateSummary rename(@PathVariable String name, @Valid @RequestBody TemplateNameRequest request) {
        return stageService.renameTemplate(name, request.name());
    }

    @DeleteMapping("/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String name) {
        stageService.deleteTemplate(name);
    }
}
