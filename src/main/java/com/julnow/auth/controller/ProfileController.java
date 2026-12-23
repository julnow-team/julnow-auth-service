package com.julnow.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.request.auth.profile.DeleteAccountRequest;
import com.julnow.auth.model.dto.request.auth.profile.ProfileRequest;
import com.julnow.auth.model.dto.response.auth.profile.ProfileResponse;
import com.julnow.auth.service.service.ProfileService;

import jakarta.validation.Valid;

// The own account of a tenant or owner. The user id always comes from the token
@RestController
@RequestMapping("/api/auth/me")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public ProfileResponse me(@AuthenticationPrincipal Long userId) {
        return profileService.find(userId);
    }

    @PutMapping
    public ProfileResponse update(@AuthenticationPrincipal Long userId, @Valid @RequestBody ProfileRequest request) {
        return profileService.update(userId, request);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @Valid @RequestBody DeleteAccountRequest request) {
        profileService.delete(userId, request.password());
    }
}
