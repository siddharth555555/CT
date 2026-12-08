package com.ct.config;

import com.ct.rbac.Permission;
import com.ct.rbac.Role;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/admin/config")
public class AdminConfigController {

    private final ConfigService configService;

    public AdminConfigController(ConfigService configService) {
        this.configService = configService;
    }

    /**
     * Re-reads app_config without a restart. Platform admins only.
     */
    @PostMapping("/reload")
    @PreAuthorize("hasRole('ADMIN')")
    public ConfigSummary reload() {
        ConfigSnapshot snapshot = configService.reload();
        return new ConfigSummary(snapshot.tokenTtlDays(), snapshot.publicPaths(), snapshot.rolePermissions());
    }

    public record ConfigSummary(int tokenTtlDays, List<String> publicPaths, Map<Role, Set<Permission>> roles) {
    }
}
