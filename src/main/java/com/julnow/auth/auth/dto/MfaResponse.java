package com.julnow.auth.auth.dto;

public record MfaResponse(String accessToken, AdminResponse admin) {
}
