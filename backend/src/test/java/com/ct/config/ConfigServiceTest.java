package com.ct.config;

import com.ct.rbac.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Startup validation of app_config rows.
 */
class ConfigServiceTest {

    private static Map<String, String> validRows() {
        Map<String, String> rows = new HashMap<>();
        rows.put("auth.dummy-otp", "123456");
        rows.put("auth.token-ttl-days", "7");
        rows.put("auth.public-paths", "/health, /auth/login");
        rows.put("supply.items", "CEMENT, SAND");
        rows.put("supply.units", "BAG, TON");
        rows.put("payment.modes", "UPI, CASH");
        rows.put("project.attributes", "CITY, PLOT_SIZE");
        rows.put("stages.NEW_BUILD", "FOUNDATION, SLAB");
        rows.put("stages.RENOVATION", "DEMOLITION");
        for (Role role : Role.values()) {
            rows.put("rbac.role." + role, "VIEW_PROJECT");
        }
        return rows;
    }

    @Test
    void validRowsHaveNoErrors() {
        assertThat(ConfigService.validate(validRows())).isEmpty();
    }

    @Test
    void reportsUnknownPermission() {
        Map<String, String> rows = validRows();
        rows.put("rbac.role.SUPPLIER", "VIEW_PROJECT,FLY_TO_MOON");

        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("unknown permission 'FLY_TO_MOON'"));
    }

    @Test
    void reportsUnknownAndMissingRoles() {
        Map<String, String> rows = validRows();
        rows.remove("rbac.role.VIEWER");
        rows.put("rbac.role.PLUMBER", "VIEW_PROJECT");

        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("unknown role 'PLUMBER'"))
                .anyMatch(error -> error.contains("rbac.role.VIEWER is missing"));
    }

    @Test
    void reportsBadSupplyItems() {
        Map<String, String> rows = validRows();
        rows.put("supply.items", "CEMENT,red bricks");
        assertThat(ConfigService.validate(rows)).anyMatch(error -> error.contains("'red bricks'"));

        rows.remove("supply.items");
        rows.remove("stages.RENOVATION");
        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("supply.items is missing"))
                .anyMatch(error -> error.contains("stages.RENOVATION is missing"));
    }

    @Test
    void reportsBadTokenTtlAndPublicPath() {
        Map<String, String> rows = validRows();
        rows.put("auth.token-ttl-days", "seven");
        rows.put("auth.public-paths", "/health,auth/login");

        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("auth.token-ttl-days"))
                .anyMatch(error -> error.contains("'auth/login' must start with /"));
    }
}
