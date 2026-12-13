package com.ct.supplier;

import com.ct.common.BaseEntity;
import com.ct.user.AppUser;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;

/**
 * A dealer / agent / dalal, identified by phone and reused across projects.
 * Can be just a contact, or linked to a user once someone logs in with the same phone.
 *
 * <p>A supplier may also fill in their own page (business name, city, delivery areas, typical delivery time)
 * and publish it to the marketplace ({@link #listedAt}). A CT admin can hide a fake page ({@link #hiddenAt}).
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

    @Column(name = "business_name", length = 120)
    private String businessName;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "about", length = 500)
    private String about;

    @Column(name = "gst_no", length = 20)
    private String gstNo;

    /** Typical days from order to delivery; null if not given. */
    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    /** Shown as text only: CT moves no money. */
    @Column(name = "min_order_text", length = 120)
    private String minOrderText;

    @Column(name = "delivery_charge_text", length = 120)
    private String deliveryChargeText;

    /** Delivers anywhere in {@link #city}, on top of {@link #pincodes}. */
    @Column(name = "citywide", nullable = false)
    private boolean citywide;

    @ElementCollection
    @CollectionTable(name = "supplier_delivery_area", joinColumns = @JoinColumn(name = "supplier_id"))
    @Column(name = "pincode", nullable = false, length = 10)
    private Set<String> pincodes = new TreeSet<>();

    /** Set when the supplier publishes their page; null while unpublished. */
    @Column(name = "listed_at")
    private Instant listedAt;

    @Column(name = "hidden_at")
    private Instant hiddenAt;

    @Column(name = "hidden_reason", length = 300)
    private String hiddenReason;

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

    /** Replaces the supplier's own page details and delivery pincodes. */
    public void updateProfile(String businessName, String city, String about, String gstNo, Integer leadTimeDays,
                              String minOrderText, String deliveryChargeText, boolean citywide,
                              Collection<String> pincodes) {
        this.businessName = businessName;
        this.city = city;
        this.about = about;
        this.gstNo = gstNo;
        this.leadTimeDays = leadTimeDays;
        this.minOrderText = minOrderText;
        this.deliveryChargeText = deliveryChargeText;
        this.citywide = citywide;
        this.pincodes.clear();
        this.pincodes.addAll(pincodes);
        if (this.name == null) {
            this.name = businessName;
        }
    }

    public void publish() {
        this.listedAt = Instant.now();
    }

    public void unpublish() {
        this.listedAt = null;
    }

    public void hide(String reason) {
        this.hiddenAt = Instant.now();
        this.hiddenReason = reason;
    }

    public void unhide() {
        this.hiddenAt = null;
        this.hiddenReason = null;
    }

    /** Listed and not hidden: shows in the marketplace. */
    public boolean isLive() {
        return listedAt != null && hiddenAt == null;
    }

    /** The business name if given, else the name sites use, else the phone. */
    public String displayName() {
        return businessName != null ? businessName : name != null ? name : phone;
    }

    /** Whether they deliver to a site with this pincode and city (either may be null). */
    public boolean deliversTo(String pincode, String siteCity) {
        return (pincode != null && pincodes.contains(pincode))
                || (citywide && city != null && siteCity != null && city.equalsIgnoreCase(siteCity.trim()));
    }

    public String getBusinessName() {
        return businessName;
    }

    public String getCity() {
        return city;
    }

    public String getAbout() {
        return about;
    }

    public String getGstNo() {
        return gstNo;
    }

    public Integer getLeadTimeDays() {
        return leadTimeDays;
    }

    public String getMinOrderText() {
        return minOrderText;
    }

    public String getDeliveryChargeText() {
        return deliveryChargeText;
    }

    public boolean isCitywide() {
        return citywide;
    }

    public Set<String> getPincodes() {
        return pincodes;
    }

    public Instant getListedAt() {
        return listedAt;
    }

    public Instant getHiddenAt() {
        return hiddenAt;
    }

    public String getHiddenReason() {
        return hiddenReason;
    }
}
