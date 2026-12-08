package com.ct.project;

import com.ct.common.BaseEntity;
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

    /** In rupees; optional. */
    @Column(name = "budget", precision = 14, scale = 2)
    private BigDecimal budget;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ProjectStatus status = ProjectStatus.PLANNING;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "target_end_date")
    private LocalDate targetEndDate;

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
     */
    public void updateDetails(String name, ProjectType projectType, ContractType contractType, BigDecimal budget,
                              ProjectStatus status, LocalDate startDate, LocalDate targetEndDate,
                              Map<String, String> attributes) {
        this.name = name;
        this.projectType = projectType;
        this.contractType = contractType;
        this.budget = budget;
        if (status != null) {
            this.status = status;
        }
        this.startDate = startDate;
        this.targetEndDate = targetEndDate;
        this.attributes.clear();
        this.attributes.putAll(attributes);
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
