package com.julnow.auth.auth;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.auth.dto.AdminResponse;

// The admin web calls this after a page reload to get the logged in admin again
@RestController
public class AdminMeController {

    private final AdminAuthService adminAuthService;

    public AdminMeController(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @GetMapping("/api/admin/me")
    public AdminResponse me(@AuthenticationPrincipal Long userId) {
        return adminAuthService.currentAdmin(userId);
    }
}
