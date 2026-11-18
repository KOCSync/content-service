package com.influencer.content.api.web;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

/**
 * JWT gia lap theo claim identity-service cap: sub = userId (UUID),
 * role (koc/business/admin/moderator), business_profile_id (chi role business).
 */
final class TestTokens {

    /** userId chung — service fake ghi nhan de assert truyen dung. */
    static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    private TestTokens() {
    }

    static JwtRequestPostProcessor business(UUID businessId) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_BUSINESS"))
                .jwt(j -> j.subject(USER_ID.toString())
                        .claim("role", "business")
                        .claim("business_profile_id", businessId.toString()));
    }

    /** BUSINESS thieu claim business_profile_id — ky vong 403 CNT_002 (BR-8.3). */
    static JwtRequestPostProcessor businessWithoutTenantClaim() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_BUSINESS"))
                .jwt(j -> j.subject(USER_ID.toString()).claim("role", "business"));
    }

    static JwtRequestPostProcessor koc() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_KOC"))
                .jwt(j -> j.subject(USER_ID.toString()).claim("role", "koc"));
    }

    static JwtRequestPostProcessor admin() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))
                .jwt(j -> j.subject(USER_ID.toString()).claim("role", "admin"));
    }

    static JwtRequestPostProcessor moderator() {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_MODERATOR"))
                .jwt(j -> j.subject(USER_ID.toString()).claim("role", "moderator"));
    }
}
