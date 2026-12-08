package com.ct.user;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A person, identified by phone number. Their role on each project lives in {@code project_member}.
 */
@Entity
@Table(name = "app_user")
public class AppUser extends BaseEntity {

    @Column(name = "phone", nullable = false, unique = true, length = 20)
    private String phone;

    @Column(name = "name", length = 120)
    private String name;

    /** Bumped on "logout everywhere"; tokens carrying an older value are rejected. */
    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    protected AppUser() {
        // for JPA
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

    public int getTokenVersion() {
        return tokenVersion;
    }

    /** Invalidates every token issued to this user so far. */
    public void revokeAllTokens() {
        tokenVersion++;
    }
}
