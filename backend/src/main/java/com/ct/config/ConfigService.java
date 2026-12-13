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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
    static final String OTP_LENGTH = "otp.length";
    static final String OTP_EXPIRY_MINUTES = "otp.expiry-minutes";
    static final String OTP_RESEND_SECONDS = "otp.resend-seconds";
    static final String OTP_MAX_SENDS_PER_HOUR = "otp.max-sends-per-hour";
    static final String OTP_MAX_ATTEMPTS = "otp.max-attempts";
    static final String OTP_MAX_SENDS_PER_IP_HOUR = "otp.max-sends-per-ip-hour";
    static final String OTP_MAX_SENDS_PER_HOUR_ALL = "otp.max-sends-per-hour-all";
    static final String SUPPLY_ITEM_LABELS = "supply.item-labels";
    static final String PLATFORM_ADMINS = "platform.admins";
    static final String STATEMENT_LINK_DAYS = "statement.link-days";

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

    /** The fixed code accepted at login when the dummy OTP provider is active (dev and tests). */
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

    /**
     * Whether a request path is reachable without a token: an exact match, or under an entry ending in
     * {@code /**} (e.g. /statements/** opens /statements/abc).
     */
    public boolean isPublicPath(String path) {
        return repository.findByConfigKey(PUBLIC_PATHS)
                .map(row -> splitList(row.getConfigValue()).stream().anyMatch(entry -> entry.endsWith("/**")
                        ? path.startsWith(entry.substring(0, entry.length() - 2)) && path.length() > entry.length() - 2
                        : entry.equals(path)))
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

    /**
     * Category code -> shown name (config supply.item-labels), in the order of supply.items. A code with no
     * label shows as itself.
     */
    public Map<String, String> supplyItemLabels() {
        Map<String, String> labels = parseLabels(repository.findByConfigKey(SUPPLY_ITEM_LABELS)
                .map(AppConfig::getConfigValue).orElse(""));
        Map<String, String> ordered = new LinkedHashMap<>();
        for (String code : splitList(required(SUPPLY_ITEMS))) {
            ordered.put(code, labels.getOrDefault(code, code));
        }
        return ordered;
    }

    /**
     * Adds a category or renames one (CT admin). Both config rows are rewritten together.
     *
     * @throws IllegalArgumentException if the code isn't UPPER_CASE letters, digits or _, or the label
     *                                  is blank or holds = or |
     */
    public void saveCategory(String code, String label) {
        if (!code.matches(CODE_REGEX) || label.isBlank() || label.contains("|") || label.contains("=")) {
            throw new IllegalArgumentException("bad category");
        }
        Map<String, String> labels = supplyItemLabels();
        labels.put(code, label.trim());
        AppConfig items = repository.findByConfigKey(SUPPLY_ITEMS).orElseThrow();
        items.change(String.join(",", labels.keySet()));
        AppConfig names = repository.findByConfigKey(SUPPLY_ITEM_LABELS).orElseThrow();
        names.change(labels.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("|")));
    }

    /** Phone numbers (+91...) of CT admins. */
    public Set<String> platformAdmins() {
        return Set.copyOf(splitList(repository.findByConfigKey(PLATFORM_ADMINS)
                .map(AppConfig::getConfigValue).orElse("")));
    }

    /** Days a dealer statement link works. */
    public int statementLinkDays() {
        return intIn(STATEMENT_LINK_DAYS, required(STATEMENT_LINK_DAYS), 1, 365);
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

    /** Digits in a login code sent by SMS. */
    public int otpLength() {
        return intIn(OTP_LENGTH, required(OTP_LENGTH), 4, 8);
    }

    /** Minutes a login code stays valid. */
    public int otpExpiryMinutes() {
        return intIn(OTP_EXPIRY_MINUTES, required(OTP_EXPIRY_MINUTES), 1, 60);
    }

    /** Seconds before the same phone can ask for another code. */
    public int otpResendSeconds() {
        return intIn(OTP_RESEND_SECONDS, required(OTP_RESEND_SECONDS), 0, 600);
    }

    /** Codes one phone can ask for in an hour. */
    public int otpMaxSendsPerHour() {
        return intIn(OTP_MAX_SENDS_PER_HOUR, required(OTP_MAX_SENDS_PER_HOUR), 1, 100);
    }

    /** Wrong codes allowed before the current code is locked. */
    public int otpMaxAttempts() {
        return intIn(OTP_MAX_ATTEMPTS, required(OTP_MAX_ATTEMPTS), 1, 20);
    }

    /** Codes one IP address can ask for in an hour. */
    public int otpMaxSendsPerIpHour() {
        return intIn(OTP_MAX_SENDS_PER_IP_HOUR, required(OTP_MAX_SENDS_PER_IP_HOUR), 1, 100_000);
    }

    /** Codes the whole app can send in an hour. */
    public int otpMaxSendsPerHourAll() {
        return intIn(OTP_MAX_SENDS_PER_HOUR_ALL, required(OTP_MAX_SENDS_PER_HOUR_ALL), 1, 1_000_000);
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
        checkInt(rows, OTP_LENGTH, 4, 8, errors);
        checkInt(rows, OTP_EXPIRY_MINUTES, 1, 60, errors);
        checkInt(rows, OTP_RESEND_SECONDS, 0, 600, errors);
        checkInt(rows, OTP_MAX_SENDS_PER_HOUR, 1, 100, errors);
        checkInt(rows, OTP_MAX_ATTEMPTS, 1, 20, errors);
        checkInt(rows, OTP_MAX_SENDS_PER_IP_HOUR, 1, 100_000, errors);
        checkInt(rows, OTP_MAX_SENDS_PER_HOUR_ALL, 1, 1_000_000, errors);
        checkInt(rows, STATEMENT_LINK_DAYS, 1, 365, errors);

        if (!rows.containsKey(SUPPLY_ITEM_LABELS)) {
            errors.add(SUPPLY_ITEM_LABELS + " is missing");
        } else {
            Map<String, String> labels = parseLabels(rows.get(SUPPLY_ITEM_LABELS));
            for (String code : splitList(rows.get(SUPPLY_ITEMS))) {
                if (!labels.containsKey(code)) {
                    errors.add(SUPPLY_ITEM_LABELS + " has no label for " + code);
                }
            }
        }
        if (!rows.containsKey(PLATFORM_ADMINS)) {
            errors.add(PLATFORM_ADMINS + " is missing");
        }
        for (String phone : splitList(rows.get(PLATFORM_ADMINS))) {
            if (!phone.matches("\\+91[6-9]\\d{9}")) {
                errors.add(PLATFORM_ADMINS + " entry '" + phone + "' must look like +919876543210");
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

    /** "CODE=Label|CODE=Label" -> map; entries without = are skipped. */
    private static Map<String, String> parseLabels(String value) {
        Map<String, String> labels = new LinkedHashMap<>();
        if (value == null) {
            return labels;
        }
        for (String entry : value.split("\\|")) {
            int eq = entry.indexOf('=');
            if (eq > 0) {
                labels.put(entry.substring(0, eq).trim(), entry.substring(eq + 1).trim());
            }
        }
        return labels;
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
