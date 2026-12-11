package com.ct.project;

import com.ct.audit.AuditAction;
import com.ct.audit.AuditLog;
import com.ct.audit.AuditTarget;
import com.ct.audit.Changes;
import com.ct.common.ApiException;
import com.ct.common.Codes;
import com.ct.common.Dates;
import com.ct.common.ErrorCode;
import com.ct.common.PhoneNumbers;
import com.ct.common.Text;
import com.ct.project.dto.AddMemberRequest;
import com.ct.config.ConfigService;
import com.ct.project.dto.MemberResponse;
import com.ct.project.dto.ProjectDetailResponse;
import com.ct.project.dto.ProjectRequest;
import com.ct.project.dto.ProjectResponse;
import com.ct.rbac.ProjectAccess;
import com.ct.rbac.Role;
import com.ct.stage.StageService;
import com.ct.supplier.ProjectSupplierRepository;
import com.ct.user.AppUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Projects and their members. Permission checks happen in the controller ({@code @PreAuthorize});
 * this class enforces the business rules.
 */
@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final ProjectMemberRepository members;
    private final AppUserRepository users;
    private final ProjectSupplierRepository suppliers;
    private final ConfigService configService;
    private final ProjectAccess access;
    private final StageService stageService;
    private final AuditLog audit;

    public ProjectService(ProjectRepository projects, ProjectMemberRepository members, AppUserRepository users,
                          ProjectSupplierRepository suppliers, ConfigService configService, ProjectAccess access,
                          StageService stageService, AuditLog audit) {
        this.projects = projects;
        this.members = members;
        this.users = users;
        this.suppliers = suppliers;
        this.configService = configService;
        this.access = access;
        this.stageService = stageService;
        this.audit = audit;
    }

    /**
     * Creates a project with its details and stage plan. The creator becomes its OWNER, or, when they
     * set it up as its CONTRACTOR, a contractor and site lead (rbac.lead: add people, edit the site), with
     * the owner invited by phone if given.
     *
     * @throws ApiException INVALID_CREATOR_ROLE for any other role; ALREADY_MEMBER if the owner's phone is
     *                      the creator's own
     */
    @Transactional
    public ProjectDetailResponse create(Long creatorId, ProjectRequest request) {
        Role role = request.myRole() == null ? Role.OWNER : request.myRole();
        if (role != Role.OWNER && role != Role.CONTRACTOR) {
            throw new ApiException(ErrorCode.INVALID_CREATOR_ROLE);
        }
        AppUser creator = users.findById(creatorId)
                .orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        Project project = new Project(request.name().trim(), request.projectType());
        applyDetails(project, request);
        projects.save(project);
        ProjectMember me = new ProjectMember(project, creator, role);
        if (role == Role.CONTRACTOR) {
            me.makeSiteLead();
        }
        members.save(me);
        String planName = stageService.buildPlan(project, request.planSource(), request.planTemplate(),
                request.planFromProjectId());
        project.setPlanName(planName.length() > 120 ? planName.substring(0, 120) : planName);
        audit.record(project.getId(), AuditTarget.PROJECT, project.getId(), AuditAction.CREATED,
                project.getName() + (role == Role.CONTRACTOR ? ", set up by the contractor" : ""));
        if (role == Role.CONTRACTOR && Text.trimToNull(request.ownerPhone()) != null) {
            add(project, request.ownerPhone(), request.ownerName(), Role.OWNER);
        }
        // Write now so createdAt is filled in the response.
        projects.flush();
        return ProjectDetailResponse.from(project, role, me.isSiteLead());
    }

    /** Full details of one project, with the caller's role on it. */
    @Transactional(readOnly = true)
    public ProjectDetailResponse details(Long projectId) {
        Project project = projects.getOrThrow(projectId);
        return ProjectDetailResponse.from(project, access.roleOf(projectId), access.isSiteLead(projectId));
    }

    /**
     * Replaces a project's details (name, type, floors, money, dates, attributes...). A type or floor
     * change adds or removes stages to match, refused if it would drop started stages.
     */
    @Transactional
    public ProjectDetailResponse updateDetails(Long projectId, ProjectRequest request) {
        Project project = projects.getOrThrow(projectId);
        List<Object> before = snapshot(project);
        ProjectType typeBefore = project.getProjectType();
        applyDetails(project, request);
        stageService.syncPlan(project, typeBefore != project.getProjectType());
        List<Object> after = snapshot(project);
        Changes changes = new Changes();
        for (int i = 0; i < DETAIL_FIELDS.size(); i++) {
            changes.field(DETAIL_FIELDS.get(i), before.get(i), after.get(i));
        }
        audit.record(projectId, AuditTarget.PROJECT, projectId, AuditAction.UPDATED, changes.text());
        projects.flush();
        return ProjectDetailResponse.from(project, access.roleOf(projectId), access.isSiteLead(projectId));
    }

    /**
     * The user's projects: first where they're an active member, then where they're an active supplier
     * (role SUPPLIER). If they're both on one project, the member role wins.
     */
    @Transactional(readOnly = true)
    public List<ProjectResponse> listFor(Long userId) {
        List<ProjectResponse> result = new ArrayList<>(
                members.findByUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                        .map(ProjectResponse::from)
                        .toList());
        Set<Long> memberOf = result.stream().map(ProjectResponse::id).collect(Collectors.toSet());
        suppliers.findBySupplierUserIdAndRemovedAtIsNullOrderByIdAsc(userId).stream()
                .filter(link -> !memberOf.contains(link.getProject().getId()))
                .map(link -> ProjectResponse.forSupplier(link.getProject()))
                .forEach(result::add);
        return result;
    }

    /** Active members of a project, oldest first. */
    @Transactional(readOnly = true)
    public List<MemberResponse> listMembers(Long projectId) {
        return members.findByProjectIdAndRemovedAtIsNullOrderByIdAsc(projectId).stream()
                .map(MemberResponse::from)
                .toList();
    }

    /**
     * Adds a person by phone. Creates the user if the number is new.
     * A previously removed member is brought back with the new role; an active one is a 409.
     * SUPPLIER is not a member role: suppliers are added through the suppliers endpoint. Only an owner
     * adds another owner, except on a site that has none yet (set up by its contractor).
     */
    @Transactional
    public MemberResponse addMember(Long projectId, AddMemberRequest request) {
        if (request.role() == Role.SUPPLIER) {
            throw new ApiException(ErrorCode.INVALID_ROLE);
        }
        if (request.role() == Role.OWNER && access.roleOf(projectId) != Role.OWNER
                && members.countByProjectIdAndRoleAndRemovedAtIsNull(projectId, Role.OWNER) > 0) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        ProjectMember member = add(projects.getOrThrow(projectId), request.phone(), request.name(), request.role());
        // Write now so createdAt/version are filled in the response.
        members.flush();
        return MemberResponse.from(member);
    }

    /** Adds (or brings back) a member by phone, creating the user if the number is new. */
    private ProjectMember add(Project project, String rawPhone, String name, Role role) {
        Long projectId = project.getId();
        String phone = PhoneNumbers.normalize(rawPhone);
        AppUser user = users.findByPhone(phone)
                .orElseGet(() -> users.save(new AppUser(phone, Text.trimToNull(name))));

        ProjectMember member = members.findByProjectIdAndUserId(projectId, user.getId())
                .map(existing -> {
                    if (existing.isActive()) {
                        throw new ApiException(ErrorCode.ALREADY_MEMBER);
                    }
                    existing.reactivate(role);
                    return existing;
                })
                .orElseGet(() -> members.save(new ProjectMember(project, user, role)));
        audit.record(projectId, AuditTarget.MEMBER, member.getId(), AuditAction.ADDED,
                (user.getName() != null ? user.getName() + " " : "") + phone + " as " + role);
        return member;
    }

    /**
     * Starts site work on a PLANNING project: status becomes ACTIVE and the start date is set to today
     * if none was recorded. (The stage plan already exists from creation.)
     */
    @Transactional
    public ProjectDetailResponse start(Long projectId) {
        Project project = projects.getOrThrow(projectId);
        project.start(Dates.today());
        audit.record(projectId, AuditTarget.PROJECT, projectId, AuditAction.STARTED);
        projects.flush();
        return ProjectDetailResponse.from(project, access.roleOf(projectId), access.isSiteLead(projectId));
    }

    /** Names of the values in {@link #snapshot}, for the audit detail. */
    private static final List<String> DETAIL_FIELDS = List.of("name", "type", "contract", "budget",
            "contractValue", "floors", "status", "startDate", "targetEndDate", "details");

    private static List<Object> snapshot(Project p) {
        return Arrays.asList(p.getName(), p.getProjectType(), p.getContractType(), p.getBudget(),
                p.getContractValue(), p.getFloors(), p.getStatus(), p.getStartDate(), p.getTargetEndDate(),
                new TreeMap<>(p.getAttributes()));
    }

    /**
     * Validates and copies the request onto the project: floors given for NEW_BUILD, end date not before
     * start date, attribute
     * names upper-cased and allowed by config key project.attributes, blank attribute values dropped.
     */
    private void applyDetails(Project project, ProjectRequest request) {
        if (request.projectType() == ProjectType.NEW_BUILD && request.floors() == null) {
            throw new ApiException(ErrorCode.FLOORS_REQUIRED);
        }
        if (request.startDate() != null && request.targetEndDate() != null
                && request.targetEndDate().isBefore(request.startDate())) {
            throw new ApiException(ErrorCode.INVALID_DATE_RANGE);
        }
        Map<String, String> attributes = new HashMap<>();
        if (request.attributes() != null) {
            var allowed = configService.projectAttributes();
            request.attributes().forEach((key, value) -> {
                String code = Codes.require(key, allowed, ErrorCode.INVALID_PROJECT_ATTRIBUTE);
                String trimmed = Text.trimToNull(value);
                if (trimmed != null) {
                    attributes.put(code, trimmed);
                }
            });
        }
        project.updateDetails(request.name().trim(), request.projectType(), request.contractType(),
                request.budget(), request.contractValue(), request.floors(), request.status(),
                request.startDate(), request.targetEndDate(), attributes);
    }

    /**
     * Removes a member but keeps their row and history. A project always keeps at least one owner, and
     * only an owner removes an owner or the site lead.
     */
    @Transactional
    public void removeMember(Long projectId, Long memberId) {
        ProjectMember member = members.findByIdAndProjectId(memberId, projectId)
                .filter(ProjectMember::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.MEMBER_NOT_FOUND));
        if ((member.getRole() == Role.OWNER || member.isSiteLead()) && access.roleOf(projectId) != Role.OWNER) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        if (member.getRole() == Role.OWNER
                && members.countByProjectIdAndRoleAndRemovedAtIsNull(projectId, Role.OWNER) <= 1) {
            throw new ApiException(ErrorCode.LAST_OWNER);
        }
        member.remove();
        AppUser user = member.getUser();
        audit.record(projectId, AuditTarget.MEMBER, memberId, AuditAction.REMOVED,
                (user.getName() != null ? user.getName() + " " : "") + user.getPhone() + " (" + member.getRole() + ")");
    }
}
