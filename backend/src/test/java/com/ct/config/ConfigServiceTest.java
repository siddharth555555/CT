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
        rows.put("attachment.types", "image/jpeg, application/pdf");
        rows.put("attachment.max-mb", "10");
        rows.put("attachment.max-per-item", "10");
        rows.put("document.categories", "DRAWING, APPROVAL");
        rows.put("document.max-mb", "25");
        rows.put("daily-log.edit-days", "1");
        rows.put("alerts.unconfirmed-days", "2");
        rows.put("rbac.lead", "MANAGE_MEMBERS,EDIT_PROJECT");
        rows.put("otp.length", "6");
        rows.put("otp.expiry-minutes", "10");
        rows.put("otp.resend-seconds", "60");
        rows.put("otp.max-sends-per-hour", "5");
        rows.put("otp.max-attempts", "5");
        rows.put("otp.max-sends-per-ip-hour", "20");
        rows.put("otp.max-sends-per-hour-all", "200");
        rows.put("supply.item-labels", "CEMENT=Cement|SAND=Sand");
        rows.put("platform.admins", "");
        rows.put("statement.link-days", "30");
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
    void checksMarketRows() {
        Map<String, String> rows = validRows();
        rows.put("supply.item-labels", "CEMENT=Cement");
        rows.put("platform.admins", "12345");
        rows.put("statement.link-days", "0");
        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("supply.item-labels has no label for SAND"))
                .anyMatch(error -> error.contains("platform.admins entry '12345'"))
                .anyMatch(error -> error.contains("statement.link-days"));
    }

    @Test
    void checksOtpLimits() {
        Map<String, String> rows = validRows();
        rows.put("otp.length", "3");
        rows.put("otp.max-attempts", "many");
        rows.remove("otp.resend-seconds");
        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("otp.length must be a whole number from 4 to 8"))
                .anyMatch(error -> error.contains("otp.max-attempts must be a whole number"))
                .anyMatch(error -> error.contains("otp.resend-seconds must be a whole number"));
    }

    @Test
    void checksLeadPermissions() {
        Map<String, String> rows = validRows();
        rows.put("rbac.lead", "MANAGE_MEMBERS,RULE_EVERYTHING");
        assertThat(ConfigService.validate(rows)).anyMatch(error -> error.contains("'RULE_EVERYTHING' in rbac.lead"));

        rows.remove("rbac.lead");
        assertThat(ConfigService.validate(rows)).anyMatch(error -> error.contains("rbac.lead is missing"));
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
        assertThat(ConfigService.validate(rows)).anyMatch(error -> error.contains("supply.items is missing"));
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

    @Test
    void reportsBadAttachmentRules() {
        Map<String, String> rows = validRows();
        rows.put("attachment.types", "image/jpeg,video/mp4");
        rows.put("attachment.max-mb", "500");
        rows.put("attachment.max-per-item", "many");

        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("'video/mp4'"))
                .anyMatch(error -> error.contains("attachment.max-mb must be a whole number from 1 to 50"))
                .anyMatch(error -> error.contains("attachment.max-per-item"));

        rows.remove("attachment.types");
        assertThat(ConfigService.validate(rows)).anyMatch(error -> error.contains("attachment.types is missing"));
    }

    @Test
    void reportsBadDailyLogAndAlertNumbers() {
        Map<String, String> rows = validRows();
        rows.put("daily-log.edit-days", "8");
        rows.put("alerts.unconfirmed-days", "0");

        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("daily-log.edit-days must be a whole number from 0 to 7"))
                .anyMatch(error -> error.contains("alerts.unconfirmed-days must be a whole number from 1 to 30"));

        rows.put("daily-log.edit-days", "0");
        rows.remove("alerts.unconfirmed-days");
        assertThat(ConfigService.validate(rows))
                .noneMatch(error -> error.contains("daily-log"))
                .anyMatch(error -> error.contains("alerts.unconfirmed-days"));
    }

    @Test
    void reportsBadDocumentRules() {
        Map<String, String> rows = validRows();
        rows.put("document.categories", "DRAWING, site plan");
        rows.put("document.max-mb", "51");

        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("document.categories entry 'site plan'"))
                .anyMatch(error -> error.contains("document.max-mb must be a whole number from 1 to 50"));

        rows.remove("document.categories");
        rows.remove("document.max-mb");
        assertThat(ConfigService.validate(rows))
                .anyMatch(error -> error.contains("document.categories is missing or empty"))
                .anyMatch(error -> error.contains("document.max-mb must be a whole number"));
    }
}
