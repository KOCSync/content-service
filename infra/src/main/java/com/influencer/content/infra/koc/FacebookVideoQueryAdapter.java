package com.influencer.content.infra.koc;

import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * BIZ-5 (multi-platform) — Facebook qua base {@link KocVideoAdapterSupport}
 * (koc-service gọi Meta Graph user_posts bằng OAuth token đã linked).
 */
@Component
public class FacebookVideoQueryAdapter extends KocVideoAdapterSupport {

    public FacebookVideoQueryAdapter(@Value("${app.koc.base-url}") String kocBaseUrl,
                                     @Value("${app.koc.internal-secret}") String internalSecret) {
        super(PlatformType.FACEBOOK, kocBaseUrl, internalSecret);
    }
}
