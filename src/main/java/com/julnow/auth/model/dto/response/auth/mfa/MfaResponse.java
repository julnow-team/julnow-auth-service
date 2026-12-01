package com.julnow.auth.model.dto.response.auth.mfa;

import com.julnow.auth.model.dto.response.auth.admin.AdminResponse;

public record MfaResponse(String accessToken, AdminResponse admin) {
}
