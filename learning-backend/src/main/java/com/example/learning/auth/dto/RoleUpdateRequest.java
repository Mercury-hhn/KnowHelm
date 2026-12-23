package com.example.learning.auth.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Request payload for selecting user role after OTP login.
 */
public record RoleUpdateRequest(@NotBlank String role, String inviteCode) {
    public RoleUpdateRequest(String role) {
        this(role, null);
    }
}
