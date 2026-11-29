package com.mahaveer.examination.security;

import com.mahaveer.examination.entity.RoleType;

public record AuthPrincipal(Long userId, String email, RoleType role) {
}
