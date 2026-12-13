package com.ct.config;

import com.ct.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One runtime setting, such as a role's permissions or the token lifetime.
 * List values are comma-separated. Rows are seeded by Flyway and edited directly in the database.
 */
@Entity
@Table(name = "app_config")
public class AppConfig extends BaseEntity {

    @Column(name = "config_key", nullable = false, unique = true, length = 100)
    private String configKey;

    @Column(name = "config_value", nullable = false)
    private String configValue;

    @Column(name = "description", length = 300)
    private String description;

    protected AppConfig() {
        // for JPA
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getConfigValue() {
        return configValue;
    }

    /** Sets a new value (only CT admin screens do this; everything else is edited in the database). */
    public void change(String value) {
        this.configValue = value;
    }

    public String getDescription() {
        return description;
    }
}
