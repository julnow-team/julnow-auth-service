package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.auth.profile.ProfileRequest;
import com.julnow.auth.model.dto.response.auth.profile.ProfileResponse;

// The own account of a tenant or owner. See docs/api-contract.md "Profile"
public interface ProfileService {

    ProfileResponse find(Long userId);

    // Null clears the phone, location or bio
    ProfileResponse update(Long userId, ProfileRequest request);

    // Wipes the personal data and keeps the id. Tenants only, it can't be undone
    void delete(Long userId, String password);
}
