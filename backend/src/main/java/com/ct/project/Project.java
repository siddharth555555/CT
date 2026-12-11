package com.ct.project;

import com.ct.common.ApiException;
import com.ct.common.BaseEntity;
import com.ct.common.ErrorCode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * One house build or renovation.
 *
 * <p>Fields the code makes decisions with are columns. Display-only details (address, plot size,
 * society name...) are {@link #attributes}, keyed by names allowed in config key project.attributes.
 */
@Entity
@Table(name = "project")
public class Project extends BaseEntity {

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "project_type", nullable = false, length = 20)
    private ProjectType projectType;

    /** Null until agreed with the contractor. */
    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", length = 20)
    private ContractType contractType;

    /** In rupees; optional. Includes material the owner buys, so it differs from the contract value. */
    @Column(name = "budget", precision = 14, scale = 2)
    private BigDecimal budget;

    /** Value agreed with the contractor, in rupees; optional. */
    @Column(name = "contract_value", precision = 14, scale = 2)
    private BigDecimal contractValue;

    /** Number of floors, ground = 1. Required for NEW_BUILD; drives the per-floor stages. */
    @Column(name = "floors")
    private Integer floors;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ProjectStatus status = ProjectStatus.PLANNING;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "target_end_date")
    private LocalDate targetEndDate;

    /** What the stage plan was set up from: "Standard", a template's name, "Copy of <site>", "Empty". */
    @Column(name = "plan_name", length = 120)
    private String planName;

    @ElementCollection
    @CollectionTable(name = "project_attribute", joinColumns = @JoinColumn(name = "project_id"))
    @MapKeyColumn(name = "attr_key", length = 40)
    @Column(name = "attr_value", nullable = false, length = 500)
    private Map<String, String> attributes = new HashMap<>();

    protected Project() {
        // for JPA
    }

    public Project(String name, ProjectType projectType) {
        this.name = name;
        this.projectType = projectType;
    }

    /**
     * Replaces the project's details. A null status keeps the current one; attributes are replaced
     * as a whole. Inputs are expected to be validated by the caller.
     *
     * @throws ApiException INVALID_STATUS_CHANGE if this would leave or re-enter PLANNING; use {@link #start}
     */
    public void updateDetails(String name, ProjectType projectType, ContractType contractType, BigDecimal budget,
                              BigDecimal contractValue, Integer floors, ProjectStatus status, LocalDate startDate,
                              LocalDate targetEndDate, Map<String, String> attributes) {
        this.name = name;
        this.projectType = projectType;
        this.contractType = contractType;
        this.budget = budget;
        this.contractValue = contractValue;
        this.floors = floors;
        if (status != null && status != this.status) {
            if (this.status == ProjectStatus.PLANNING || status == ProjectStatus.PLANNING) {
                throw new ApiException(ErrorCode.INVALID_STATUS_CHANGE);
            }
            this.status = status;
        }
        this.startDate = startDate;
        this.targetEndDate = targetEndDate;
        this.attributes.clear();
        this.attributes.putAll(attributes);
    }

    /**
     * Moves a PLANNING project to ACTIVE. The recorded start date is kept; if none, it becomes today.
     *
     * @throws ApiException PROJECT_ALREADY_STARTED if the project is not in PLANNING
     */
    public void start(LocalDate today) {
        if (status != ProjectStatus.PLANNING) {
            throw new ApiException(ErrorCode.PROJECT_ALREADY_STARTED);
        }
        status = ProjectStatus.ACTIVE;
        if (startDate == null) {
            startDate = today;
        }
    }

    /** The handover is done: the site is COMPLETED (an owner or site lead can set it back to ACTIVE). */
    public void complete() {
        status = ProjectStatus.COMPLETED;
    }

    /** @throws ApiException PROJECT_COMPLETED once the site is handed over: no new orders or trucks */
    public void requireNotCompleted() {
        if (status == ProjectStatus.COMPLETED) {
            throw new ApiException(ErrorCode.PROJECT_COMPLETED);
        }
    }

    /** Records what the stage plan was set up from; set once, on creation. */
    public void setPlanName(String planName) {
        this.planName = planName;
    }

    public String getPlanName() {
        return planName;
    }

    public String getName() {
        return name;
    }

    public ProjectType getProjectType() {
        return projectType;
    }

    public ContractType getContractType() {
        return contractType;
    }

    public BigDecimal getBudget() {
        return budget;
    }

    public BigDecimal getContractValue() {
        return contractValue;
    }

    public Integer getFloors() {
        return floors;
    }

    public ProjectStatus getStatus() {
        return status;
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public LocalDate getTargetEndDate() {
        return targetEndDate;
    }

    public Map<String, String> getAttributes() {
        return attributes;
    }
}
