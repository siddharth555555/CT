package com.ct.stage;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.project.ProjectType;
import com.ct.stage.dto.StageTemplateSummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface StageTemplateRepository extends JpaRepository<StageTemplate, Long> {

    /** The standard plan for a project type (rows without an owner). */
    List<StageTemplate> findByProjectTypeAndOwnerUserIdIsNullOrderBySeqAsc(ProjectType projectType);

    List<StageTemplate> findByOwnerUserIdAndTemplateNameOrderBySeqAsc(Long ownerUserId, String templateName);

    boolean existsByOwnerUserIdAndTemplateName(Long ownerUserId, String templateName);

    /** One line per template the person saved, by name. */
    @Query("select new com.ct.stage.dto.StageTemplateSummary(t.templateName, t.projectType, count(t)) "
            + "from StageTemplate t where t.ownerUserId = :owner "
            + "group by t.templateName, t.projectType order by t.templateName")
    List<StageTemplateSummary> summariesFor(Long owner);

    /** The person's template with this name, in order, or TEMPLATE_NOT_FOUND. */
    default List<StageTemplate> getOrThrow(Long ownerUserId, String templateName) {
        List<StageTemplate> rows = findByOwnerUserIdAndTemplateNameOrderBySeqAsc(ownerUserId, templateName);
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.TEMPLATE_NOT_FOUND);
        }
        return rows;
    }
}
