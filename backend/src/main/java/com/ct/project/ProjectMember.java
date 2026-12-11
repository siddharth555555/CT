package com.ct.project;

import com.ct.common.BaseEntity;
import com.ct.rbac.Role;
import com.ct.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A person's role on a project. Removing a member sets removedAt instead of deleting the row,
 * so their past entries keep pointing at a real member.
 */
@Entity
@Table(name = "project_member")
public class ProjectMember extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private Role role;

    @Column(name = "removed_at")
    private Instant removedAt;

    /** Set up the site without being its owner; gets the extra permissions in config key rbac.lead. */
    @Column(name = "site_lead", nullable = false)
    private boolean siteLead;

    protected ProjectMember() {
        // for JPA
    }

    public ProjectMember(Project project, AppUser user, Role role) {
        this.project = project;
        this.user = user;
        this.role = role;
    }

    /** Marks the member who set up the site as a contractor, before any owner joined. */
    public void makeSiteLead() {
        this.siteLead = true;
    }

    public boolean isSiteLead() {
        return siteLead;
    }

    public Project getProject() {
        return project;
    }

    public AppUser getUser() {
        return user;
    }

    public Role getRole() {
        return role;
    }

    public Instant getRemovedAt() {
        return removedAt;
    }

    public boolean isActive() {
        return removedAt == null;
    }

    public void remove() {
        this.removedAt = Instant.now();
    }

    /** Brings back a previously removed member, possibly with a new role. */
    public void reactivate(Role newRole) {
        this.role = newRole;
        this.removedAt = null;
    }
}
