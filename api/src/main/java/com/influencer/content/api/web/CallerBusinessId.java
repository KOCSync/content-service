package com.influencer.content.api.web;

import com.influencer.content.api.security.TokenRoles;
import com.influencer.content.api.web.error.ApiException;
import com.influencer.content.api.web.error.ErrorCode;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

/**
 * SEC-1 / BR-8.3 — tinh tenant (businessId) cho caller tu JWT da verify.
 * Gop 5 ban callerBusinessId rieng le truoc day (Shipment/Draft/Post/Obligation/Inventory).
 *
 * <ul>
 *   <li>ADMIN / KOC / MODERATOR — khong loc tenant -> null
 *       (MODERATOR xem toan bo published-posts: da chot).</li>
 *   <li>BUSINESS — lay claim {@code business_profile_id}; thieu claim -> 403 CNT_002.</li>
 * </ul>
 *
 * <p>Cac endpoint khong cho KOC/MODERATOR vao (@PreAuthorize) van dung duoc nay —
 * chi nhanh hon thoi khong doi hanh vi.</p>
 */
public final class CallerBusinessId {

    private CallerBusinessId() {
    }

    public static UUID of(Jwt jwt) {
        if (TokenRoles.isAdmin(jwt) || TokenRoles.isRole(jwt, "koc")
                || TokenRoles.isRole(jwt, "moderator")) {
            return null;
        }
        UUID businessId = TokenRoles.businessProfileId(jwt);
        if (businessId == null) {
            throw new ApiException(ErrorCode.CNT_002,
                    "Thiếu claim business_profile_id trong token (BR-8.3)");
        }
        return businessId;
    }
}
