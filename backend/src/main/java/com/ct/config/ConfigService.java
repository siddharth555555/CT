package com.ct.config;

import com.ct.project.ProjectType;
import com.ct.rbac.Permission;
import com.ct.rbac.Role;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Typed access to the {@code app_config} table.
 *
 * <p>Nothing is cached: every call reads the current row, so an edited value applies on the next
 * request with no restart. All rows are validated once at startup and the app refuses to start if
 * any are wrong. A row broken while the app is running fails safe: unknown permissions grant
 * nothing, and a broken required value throws an {@link IllegalStateException}.
 */
@Service
public class ConfigService {

    static final String DUMMY_OTP = "auth.dummy-otp";
    static final String TOKEN_TTL_DAYS = "auth.token-ttl-days";
    static final String PUBLIC_PATHS = "auth.public-paths";
    static final String ROLE_PREFIX = "rbac.role.";
    static final String SUPPLY_ITEMS = "supply.items";
    static final String PROJECT_ATTRIBUTES = "project.attributes";
    static final String SUPPLY_UNITS = "supply.units";
    static final String PAYMENT_MODES = "payment.modes";
    static final String STAGES_PREFIX = "stages.";

    /** Config rows that hold a list of codes, e.g. CEMENT or SOCIETY_NAME. One stage list per project type. */
    private static final List<String> CODE_LISTS = codeListKeys();
    private static final String CODE_REGEX = "[A-Z][A-Z0-9_]*";

    private static final Logger log = LoggerFactory.getLogger(ConfigService.class);

    private final AppConfigRepository repository;

    public ConfigService(AppConfigRepository repository) {
        this.repository = repository;
    }

    /** Stops startup if any config row is missing or invalid, listing every problem found. */
    @PostConstruct
    void validateOnStartup() {
        Map<String, String> rows = new HashMap<>();
        repository.findAll().forEach(row -> rows.put(row.getConfigKey(), row.getConfigValue()));

        List<String> errors = validate(rows);
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Invalid app_config: " + String.join("; ", errors));
        }
        log.info("app_config is valid ({} rows)", rows.size());
    }

    /** The fixed OTP accepted at login until a real OTP provider is added. */
    public String dummyOtp() {
        String otp = required(DUMMY_OTP);
        if (otp.isBlank()) {
            throw new IllegalStateException(DUMMY_OTP + " is blank");
        }
        return otp.trim();
    }

    /** How many days a login token stays valid. */
    public int tokenTtlDays() {
        String raw = required(TOKEN_TTL_DAYS);
        try {
            int days = Integer.parseInt(raw.trim());
            if (days < 1) {
                throw new IllegalStateException(TOKEN_TTL_DAYS + " must be at least 1");
            }
            return days;
        } catch (NumberFormatException e) {
            throw new IllegalStateException(TOKEN_TTL_DAYS + " must be a whole number, got '" + raw + "'");
        }
    }

    /** Whether a request path is reachable without a token (exact match). */
    public boolean isPublicPath(String path) {
        return repository.findByConfigKey(PUBLIC_PATHS)
                .map(row -> splitList(row.getConfigValue()).contains(path))
                .orElse(false);
    }

    /** What a role may do. A missing row or an unknown permission name grants nothing. */
    public Set<Permission> permissionsFor(Role role) {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        repository.findByConfigKey(ROLE_PREFIX + role).ifPresent(row -> {
            for (String name : splitList(row.getConfigValue())) {
                try {
                    permissions.add(Permission.valueOf(name));
                } catch (IllegalArgumentException e) {
                    log.warn("Ignoring unknown permission '{}' in {}{}", name, ROLE_PREFIX, role);
                }
            }
        });
        return permissions;
    }

    /** Item codes a supplier can be tagged with, e.g. CEMENT, SAND. */
    public Set<String> supplyItems() {
        return Set.copyOf(splitList(required(SUPPLY_ITEMS)));
    }

    /** Units an order line may use, e.g. BAG, TON. */
    public Set<String> supplyUnits() {
        return Set.copyOf(splitList(required(SUPPLY_UNITS)));
    }

    /** Payment modes, e.g. UPI, CASH. */
    public Set<String> paymentModes() {
        return Set.copyOf(splitList(required(PAYMENT_MODES)));
    }

    /** Stage codes, in order, that a project of this type starts with. */
    public List<String> stagesFor(ProjectType type) {
        return splitList(required(STAGES_PREFIX + type));
    }

    /** Extra detail fields a project may have, e.g. CITY, PLOT_SIZE. */
    public Set<String> projectAttributes() {
        return Set.copyOf(splitList(required(PROJECT_ATTRIBUTES)));
    }

    /**
     * Checks a full set of config rows and returns every problem found (empty if valid).
     */
    static List<String> validate(Map<String, String> rows) {
        List<String> errors = new ArrayList<>();

        String otp = rows.get(DUMMY_OTP);
        if (otp == null || otp.isBlank()) {
            errors.add(DUMMY_OTP + " is missing");
        }

        String ttl = rows.get(TOKEN_TTL_DAYS);
        try {
            if (ttl == null || Integer.parseInt(ttl.trim()) < 1) {
                errors.add(TOKEN_TTL_DAYS + " must be a whole number of at least 1");
            }
        } catch (NumberFormatException e) {
            errors.add(TOKEN_TTL_DAYS + " must be a whole number of at least 1, got '" + ttl + "'");
        }

        for (String path : splitList(rows.get(PUBLIC_PATHS))) {
            if (!path.startsWith("/")) {
                errors.add(PUBLIC_PATHS + " entry '" + path + "' must start with /");
            }
        }

        for (String key : CODE_LISTS) {
            List<String> codes = splitList(rows.get(key));
            if (codes.isEmpty()) {
                errors.add(key + " is missing or empty");
            }
            for (String code : codes) {
                if (!code.matches(CODE_REGEX)) {
                    errors.add(key + " entry '" + code + "' must be UPPER_CASE letters, digits or _");
                }
            }
        }

        for (Map.Entry<String, String> row : rows.entrySet()) {
            if (!row.getKey().startsWith(ROLE_PREFIX)) {
                continue;
            }
            String roleName = row.getKey().substring(ROLE_PREFIX.length());
            if (!isEnumName(Role.class, roleName)) {
                errors.add("unknown role '" + roleName + "'; valid roles: " + Arrays.toString(Role.values()));
            }
            for (String permission : splitList(row.getValue())) {
                if (!isEnumName(Permission.class, permission)) {
                    errors.add("unknown permission '" + permission + "' in " + row.getKey());
                }
            }
        }
        for (Role role : Role.values()) {
            if (!rows.containsKey(ROLE_PREFIX + role)) {
                errors.add(ROLE_PREFIX + role + " is missing");
            }
        }
        return errors;
    }

    private static List<String> codeListKeys() {
        List<String> keys = new ArrayList<>(List.of(SUPPLY_ITEMS, SUPPLY_UNITS, PAYMENT_MODES, PROJECT_ATTRIBUTES));
        for (ProjectType type : ProjectType.values()) {
            keys.add(STAGES_PREFIX + type);
        }
        return List.copyOf(keys);
    }

    private String required(String key) {
        return repository.findByConfigKey(key)
                .map(AppConfig::getConfigValue)
                .orElseThrow(() -> new IllegalStateException(key + " is missing from app_config"));
    }

    /** Splits a comma-separated value, trimming spaces and dropping empty entries. */
    private static List<String> splitList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static <E extends Enum<E>> boolean isEnumName(Class<E> type, String name) {
        return Arrays.stream(type.getEnumConstants()).anyMatch(e -> e.name().equals(name));
    }
}
