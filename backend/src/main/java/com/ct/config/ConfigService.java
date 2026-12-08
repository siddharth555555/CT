package com.ct.config;

import com.ct.common.ApiException;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * Holds the current config in memory. Loaded and validated at startup (invalid config stops the app),
 * and reloadable at runtime (invalid config is rejected and the old one is kept).
 */
@Service
public class ConfigService {

    private static final Logger log = LoggerFactory.getLogger(ConfigService.class);

    private final AppConfigRepository repository;
    private volatile ConfigSnapshot current;

    public ConfigService(AppConfigRepository repository) {
        this.repository = repository;
    }

    @PostConstruct
    void loadAtStartup() {
        current = readAndValidate();
        log.info("Loaded app_config: {} roles, public paths {}",
                current.rolePermissions().size(), current.publicPaths());
    }

    public ConfigSnapshot current() {
        return current;
    }

    /**
     * Re-reads the table. If the new rows are invalid, keeps the current config and throws a 400.
     */
    public ConfigSnapshot reload() {
        try {
            ConfigSnapshot fresh = readAndValidate();
            current = fresh;
            log.info("Reloaded app_config");
            return fresh;
        } catch (ConfigValidationException e) {
            log.warn("Rejected app_config reload: {}", e.getErrors());
            throw ApiException.badRequest(e.getMessage() + " (previous config kept)");
        }
    }

    public boolean isPublicPath(String path) {
        return current.publicPaths().contains(path);
    }

    private ConfigSnapshot readAndValidate() {
        Map<String, String> rows = new HashMap<>();
        for (AppConfig row : repository.findAll()) {
            rows.put(row.getConfigKey(), row.getConfigValue());
        }
        return ConfigSnapshot.from(rows);
    }
}
