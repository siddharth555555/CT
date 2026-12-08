package com.ct.config;

import com.ct.rbac.Permission;
import com.ct.rbac.Role;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A validated, immutable view of the app_config table.
 */
public record ConfigSnapshot(
        String dummyOtp,
        int tokenTtlDays,
        List<String> publicPaths,
        Map<Role, Set<Permission>> rolePermissions) {

    static final String DUMMY_OTP = "auth.dummy-otp";
    static final String TOKEN_TTL_DAYS = "auth.token-ttl-days";
    static final String PUBLIC_PATHS = "auth.public-paths";
    static final String ROLE_PREFIX = "rbac.role.";

    public Set<Permission> permissionsFor(Role role) {
        return rolePermissions.getOrDefault(role, Set.of());
    }

    /**
     * Builds a snapshot from raw key/value rows, collecting every problem before failing.
     *
     * @throws ConfigValidationException listing all problems found
     */
    public static ConfigSnapshot from(Map<String, String> rows) {
        List<String> errors = new ArrayList<>();

        String dummyOtp = rows.get(DUMMY_OTP);
        if (dummyOtp == null || dummyOtp.isBlank()) {
            errors.add(DUMMY_OTP + " is missing");
        }

        int ttlDays = 0;
        String ttlRaw = rows.get(TOKEN_TTL_DAYS);
        try {
            ttlDays = Integer.parseInt(ttlRaw == null ? "" : ttlRaw.trim());
            if (ttlDays < 1) {
                errors.add(TOKEN_TTL_DAYS + " must be at least 1");
            }
        } catch (NumberFormatException e) {
            errors.add(TOKEN_TTL_DAYS + " must be a whole number, got '" + ttlRaw + "'");
        }

        List<String> publicPaths = splitList(rows.get(PUBLIC_PATHS));
        for (String path : publicPaths) {
            if (!path.startsWith("/")) {
                errors.add(PUBLIC_PATHS + " entry '" + path + "' must start with /");
            }
        }

        Map<Role, Set<Permission>> rolePermissions = new EnumMap<>(Role.class);
        for (Map.Entry<String, String> row : rows.entrySet()) {
            if (!row.getKey().startsWith(ROLE_PREFIX)) {
                continue;
            }
            String roleName = row.getKey().substring(ROLE_PREFIX.length());
            Role role = parseEnum(Role.class, roleName);
            if (role == null) {
                errors.add("unknown role '" + roleName + "' in " + row.getKey()
                        + "; valid roles: " + Arrays.toString(Role.values()));
                continue;
            }
            Set<Permission> permissions = EnumSet.noneOf(Permission.class);
            for (String permissionName : splitList(row.getValue())) {
                Permission permission = parseEnum(Permission.class, permissionName);
                if (permission == null) {
                    errors.add("unknown permission '" + permissionName + "' in " + row.getKey()
                            + "; valid permissions: " + Arrays.toString(Permission.values()));
                } else {
                    permissions.add(permission);
                }
            }
            rolePermissions.put(role, Collections.unmodifiableSet(permissions));
        }
        for (Role role : Role.values()) {
            if (!rolePermissions.containsKey(role)) {
                errors.add(ROLE_PREFIX + role + " is missing");
            }
        }

        if (!errors.isEmpty()) {
            throw new ConfigValidationException(errors);
        }
        return new ConfigSnapshot(dummyOtp.trim(), ttlDays, List.copyOf(publicPaths),
                Collections.unmodifiableMap(rolePermissions));
    }

    private static List<String> splitList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String name) {
        try {
            return Enum.valueOf(type, name.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
