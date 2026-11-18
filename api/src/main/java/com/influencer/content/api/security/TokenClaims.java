package com.influencer.content.api.security;

/** Tên claim trong JWT do identity-service cấp. */
public final class TokenClaims {

    public static final String ROLE = "role";

    /** Tenant boundary — BR-8.3 (chỉ có với role business). */
    public static final String BUSINESS_PROFILE_ID = "business_profile_id";

    private TokenClaims() {
    }
}
