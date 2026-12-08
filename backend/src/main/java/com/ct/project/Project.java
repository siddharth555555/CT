package com.ct.project;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One house build or renovation.
 */
@Entity
@Table(name = "project")
public class Project extends BaseEntity {

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    protected Project() {
        // for JPA
    }

    public Project(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }
}
