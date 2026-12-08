package com.ct.config;

import com.ct.rbac.Permission;
import com.ct.rbac.Role;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfigSnapshotTest {

    private static Map<String, String> validRows() {
        Map<String, String> rows = new HashMap<>();
        rows.put("auth.dummy-otp", "123456");
        rows.put("auth.token-ttl-days", "7");
        rows.put("auth.public-paths", "/health, /auth/login");
        for (Role role : Role.values()) {
            rows.put("rbac.role." + role, "VIEW_PROJECT");
        }
        rows.put("rbac.role.OWNER", "VIEW_PROJECT, MANAGE_MEMBERS");
        return rows;
    }

    @Test
    void parsesValidRows() {
        ConfigSnapshot snapshot = ConfigSnapshot.from(validRows());

        assertThat(snapshot.dummyOtp()).isEqualTo("123456");
        assertThat(snapshot.tokenTtlDays()).isEqualTo(7);
        assertThat(snapshot.publicPaths()).containsExactly("/health", "/auth/login");
        assertThat(snapshot.permissionsFor(Role.OWNER))
                .containsExactlyInAnyOrder(Permission.VIEW_PROJECT, Permission.MANAGE_MEMBERS);
        assertThat(snapshot.permissionsFor(Role.DEALER)).containsExactly(Permission.VIEW_PROJECT);
    }

    @Test
    void rejectsUnknownPermission() {
        Map<String, String> rows = validRows();
        rows.put("rbac.role.DEALER", "VIEW_PROJECT,FLY_TO_MOON");

        assertThatThrownBy(() -> ConfigSnapshot.from(rows))
                .isInstanceOf(ConfigValidationException.class)
                .hasMessageContaining("unknown permission 'FLY_TO_MOON'");
    }

    @Test
    void rejectsUnknownRoleAndMissingRole() {
        Map<String, String> rows = validRows();
        rows.remove("rbac.role.VIEWER");
        rows.put("rbac.role.PLUMBER", "VIEW_PROJECT");

        assertThatThrownBy(() -> ConfigSnapshot.from(rows))
                .isInstanceOf(ConfigValidationException.class)
                .hasMessageContaining("unknown role 'PLUMBER'")
                .hasMessageContaining("rbac.role.VIEWER is missing");
    }

    @Test
    void rejectsBadTokenTtl() {
        Map<String, String> rows = validRows();
        rows.put("auth.token-ttl-days", "seven");

        assertThatThrownBy(() -> ConfigSnapshot.from(rows))
                .isInstanceOf(ConfigValidationException.class)
                .hasMessageContaining("auth.token-ttl-days must be a whole number");
    }
}
