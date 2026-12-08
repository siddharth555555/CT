package com.ct.supplier;

import com.ct.common.BaseEntity;
import com.ct.user.AppUser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * A dealer / agent / dalal, identified by phone and reused across projects.
 * Can be just a contact, or linked to a user once someone logs in with the same phone.
 */
@Entity
@Table(name = "supplier")
public class Supplier extends BaseEntity {

    @Column(name = "phone", nullable = false, unique = true, length = 20)
    private String phone;

    @Column(name = "name", length = 120)
    private String name;

    /** Null while the supplier is only a contact. */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", unique = true)
    private AppUser user;

    protected Supplier() {
        // for JPA
    }

    public Supplier(String phone, String name) {
        this.phone = phone;
        this.name = name;
    }

    public String getPhone() {
        return phone;
    }

    public String getName() {
        return name;
    }

    public AppUser getUser() {
        return user;
    }

    public boolean isRegistered() {
        return user != null;
    }

    /** Sets the name only if none is saved yet, so one project can't rename a shared supplier. */
    public void nameIfMissing(String newName) {
        if (this.name == null && newName != null) {
            this.name = newName;
        }
    }

    public void linkUser(AppUser user) {
        this.user = user;
    }
}
