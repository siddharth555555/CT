package com.ct.user;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A person, identified by phone number. Their role on each project lives in {@code project_member}.
 * Someone added by phone exists before they ever log in; until then they are "invited", not joined.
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

    /** When they first logged in; null while they are only invited (added by someone, never logged in). */
    @Column(name = "first_login_at")
    private Instant firstLoginAt;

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

    /** How the person is shown to others: their name, or their phone if they have none. */
    public String displayName() {
        return name != null ? name : phone;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    /** Whether they have logged in at least once. */
    public boolean hasJoined() {
        return firstLoginAt != null;
    }

    public Instant getFirstLoginAt() {
        return firstLoginAt;
    }

    /** Called on each login; only the first one is kept. */
    public void markLoggedIn() {
        if (firstLoginAt == null) {
            firstLoginAt = Instant.now();
        }
    }

    /** Invalidates every token issued to this user so far. */
    public void revokeAllTokens() {
        tokenVersion++;
    }
}
