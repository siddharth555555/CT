package com.ct.admin;

import com.ct.config.ConfigService;
import com.ct.security.CurrentUser;
import com.ct.user.AppUserRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * CT admin: a user whose phone is in config platform.admins. Admins keep the category list, hide fake
 * supplier pages and read the platform history. They don't see sites or money.
 */
@Component("admin")
public class AdminAccess {

    private final ConfigService configService;
    private final AppUserRepository users;

    public AdminAccess(ConfigService configService, AppUserRepository users) {
        this.configService = configService;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public boolean isAdmin() {
        return CurrentUser.idIfPresent()
                .flatMap(users::findById)
                .map(user -> configService.platformAdmins().contains(user.getPhone()))
                .orElse(false);
    }
}
