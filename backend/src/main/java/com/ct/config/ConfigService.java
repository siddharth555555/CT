package com.ct.config;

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
    static final String LEAD_PERMISSIONS = "rbac.lead";
    static final String SUPPLY_ITEMS = "supply.items";
    static final String PROJECT_ATTRIBUTES = "project.attributes";
    static final String SUPPLY_UNITS = "supply.units";
    static final String PAYMENT_MODES = "payment.modes";
    static final String ATTACHMENT_TYPES = "attachment.types";
    static final String ATTACHMENT_MAX_MB = "attachment.max-mb";
    static final String ATTACHMENT_MAX_PER_ITEM = "attachment.max-per-item";
    static final String DOCUMENT_CATEGORIES = "document.categories";
    static final String DOCUMENT_MAX_MB = "document.max-mb";
    static final String DAILY_LOG_EDIT_DAYS = "daily-log.edit-days";
    static final String ALERTS_UNCONFIRMED_DAYS = "alerts.unconfirmed-days";

    /** File types the app can recognise from their bytes; attachment.types must be a subset. */
    public static final Set<String> KNOWN_FILE_TYPES =
            Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");
    /** Hard ceiling for attachment.max-mb and document.max-mb; matches spring.servlet.multipart.max-file-size. */
    static final int ATTACHMENT_MB_CEILING = 50;

    /** Config rows that hold a list of codes, e.g. CEMENT or SOCIETY_NAME. */
    private static final List<String> CODE_LISTS =
            List.of(SUPPLY_ITEMS, SUPPLY_UNITS, PAYMENT_MODES, PROJECT_ATTRIBUTES, DOCUMENT_CATEGORIES);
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

    /** Extra permissions for a site lead (the contractor who set up the site). Unknown names grant nothing. */
    public Set<Permission> leadPermissions() {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        repository.findByConfigKey(LEAD_PERMISSIONS).ifPresent(row -> {
            for (String name : splitList(row.getConfigValue())) {
                if (isEnumName(Permission.class, name)) {
                    permissions.add(Permission.valueOf(name));
                } else {
                    log.warn("Ignoring unknown permission '{}' in {}", name, LEAD_PERMISSIONS);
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

    /** Extra detail fields a project may have, e.g. CITY, PLOT_SIZE. */
    public Set<String> projectAttributes() {
        return Set.copyOf(splitList(required(PROJECT_ATTRIBUTES)));
    }

    /** Content types that can be attached, e.g. image/jpeg. */
    public Set<String> attachmentTypes() {
        return Set.copyOf(splitList(required(ATTACHMENT_TYPES)));
    }

    /** Largest attachment in bytes. */
    public long attachmentMaxBytes() {
        return intIn(ATTACHMENT_MAX_MB, required(ATTACHMENT_MAX_MB), 1, ATTACHMENT_MB_CEILING) * 1024L * 1024L;
    }

    /** Most live attachments one item (delivery, bill, stage, payment request) may have. */
    public int attachmentMaxPerItem() {
        return intIn(ATTACHMENT_MAX_PER_ITEM, required(ATTACHMENT_MAX_PER_ITEM), 1, 100);
    }

    /** Kinds of vault document, e.g. DRAWING, APPROVAL. */
    public Set<String> documentCategories() {
        return Set.copyOf(splitList(required(DOCUMENT_CATEGORIES)));
    }

    /** Largest vault document in bytes. */
    public long documentMaxBytes() {
        return intIn(DOCUMENT_MAX_MB, required(DOCUMENT_MAX_MB), 1, ATTACHMENT_MB_CEILING) * 1024L * 1024L;
    }

    /** How many past days a daily log can still be saved (0 = today only). */
    public int dailyLogEditDays() {
        return intIn(DAILY_LOG_EDIT_DAYS, required(DAILY_LOG_EDIT_DAYS), 0, 7);
    }

    /** Days a recorded delivery may wait for the site's check before it becomes an alert. */
    public int alertsUnconfirmedDays() {
        return intIn(ALERTS_UNCONFIRMED_DAYS, required(ALERTS_UNCONFIRMED_DAYS), 1, 30);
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

        List<String> types = splitList(rows.get(ATTACHMENT_TYPES));
        if (types.isEmpty()) {
            errors.add(ATTACHMENT_TYPES + " is missing or empty");
        }
        for (String type : types) {
            if (!KNOWN_FILE_TYPES.contains(type)) {
                errors.add(ATTACHMENT_TYPES + " entry '" + type + "' must be one of " + KNOWN_FILE_TYPES);
            }
        }
        checkInt(rows, ATTACHMENT_MAX_MB, 1, ATTACHMENT_MB_CEILING, errors);
        checkInt(rows, ATTACHMENT_MAX_PER_ITEM, 1, 100, errors);
        checkInt(rows, DOCUMENT_MAX_MB, 1, ATTACHMENT_MB_CEILING, errors);
        checkInt(rows, DAILY_LOG_EDIT_DAYS, 0, 7, errors);
        checkInt(rows, ALERTS_UNCONFIRMED_DAYS, 1, 30, errors);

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
        if (!rows.containsKey(LEAD_PERMISSIONS)) {
            errors.add(LEAD_PERMISSIONS + " is missing");
        }
        for (String permission : splitList(rows.get(LEAD_PERMISSIONS))) {
            if (!isEnumName(Permission.class, permission)) {
                errors.add("unknown permission '" + permission + "' in " + LEAD_PERMISSIONS);
            }
        }
        for (Role role : Role.values()) {
            if (!rows.containsKey(ROLE_PREFIX + role)) {
                errors.add(ROLE_PREFIX + role + " is missing");
            }
        }
        return errors;
    }

    private static void checkInt(Map<String, String> rows, String key, int min, int max, List<String> errors) {
        try {
            intIn(key, rows.get(key), min, max);
        } catch (IllegalStateException e) {
            errors.add(e.getMessage());
        }
    }

    /** Parses a whole number in [min, max], or throws IllegalStateException naming the key. */
    private static int intIn(String key, String raw, int min, int max) {
        String problem = key + " must be a whole number from " + min + " to " + max + ", got '" + raw + "'";
        try {
            int value = Integer.parseInt(raw == null ? "" : raw.trim());
            if (value < min || value > max) {
                throw new IllegalStateException(problem);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalStateException(problem);
        }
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
