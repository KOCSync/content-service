package com.influencer.content.api.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Locale;
import java.util.UUID;

/** Đọc nhanh userId/role/tenant từ JWT do identity-service cấp. */
public final class TokenRoles {

    private TokenRoles() {
    }

    public static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    /** Claim role ở dạng lowercase ("business"/"koc"/"admin"). */
    public static boolean isAdmin(Jwt jwt) {
        String role = jwt.getClaimAsString(TokenClaims.ROLE);
        return role != null && "admin".equals(role.toLowerCase(Locale.ROOT));
    }

    public static boolean isRole(Jwt jwt, String role) {
        String claim = jwt.getClaimAsString(TokenClaims.ROLE);
        return claim != null && role.equals(claim.toLowerCase(Locale.ROOT));
    }

    /**
     * Tenant id (claim business_profile_id) — ADMIN trả về null (không lọc tenant).
     * Business thiếu claim bị chặn ở controller (BR-8.3).
     */
    public static UUID businessProfileId(Jwt jwt) {
        if (isAdmin(jwt)) {
            return null;
        }
        String claim = jwt.getClaimAsString(TokenClaims.BUSINESS_PROFILE_ID);
        return claim == null || claim.isBlank() ? null : UUID.fromString(claim);
    }
}
