package com.ct.notify;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A browser that asked for push alerts: its Web Push endpoint and keys. One user may have several. */
@Entity
@Table(name = "push_subscription")
public class PushSubscription extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "endpoint", nullable = false, unique = true, length = 1000)
    private String endpoint;

    @Column(name = "p256dh", nullable = false, length = 200)
    private String p256dh;

    @Column(name = "auth", nullable = false, length = 100)
    private String auth;

    protected PushSubscription() {
        // for JPA
    }

    public PushSubscription(Long userId, String endpoint, String p256dh, String auth) {
        this.userId = userId;
        this.endpoint = endpoint;
        this.p256dh = p256dh;
        this.auth = auth;
    }

    /** The same browser signed in as someone else, or renewed its keys. */
    public void reassign(Long newUserId, String newP256dh, String newAuth) {
        this.userId = newUserId;
        this.p256dh = newP256dh;
        this.auth = newAuth;
    }

    public Long getUserId() {
        return userId;
    }

    public String getEndpoint() {
        return endpoint;
    }
}
