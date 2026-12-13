package com.ct.home;

import com.ct.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The first screen after login, shaped by what the user is (owner, contractor, site team, supplier, admin). */
@RestController
public class HomeController {

    private final HomeService homeService;

    public HomeController(HomeService homeService) {
        this.homeService = homeService;
    }

    @GetMapping("/me/home")
    public HomeResponse home() {
        return homeService.home(CurrentUser.id());
    }
}
