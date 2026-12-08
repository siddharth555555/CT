package com.ct.user;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A person, identified by phone number. What they can do on each project lives in project_member.
 */
@Entity
@Table(name = "app_user")
public class AppUser extends BaseEntity {

    @Column(name = "phone", nullable = false, unique = true, length = 20)
    private String phone;

    @Column(name = "name", length = 120)
    private String name;

    @Column(name = "is_admin", nullable = false)
    private boolean admin;

    /** Bumped to sign the user out everywhere: tokens carrying an older value are rejected. */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    protected AppUser() {
    }

    public AppUser(String phone, String name) {
        this.phone = phone;
        this.name = name;
    }

    public String getPhone() {
        return phone;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public boolean isAdmin() {
        return admin;
    }

    public void setAdmin(boolean admin) {
        this.admin = admin;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public void revokeAllTokens() {
        tokenVersion++;
    }
}
