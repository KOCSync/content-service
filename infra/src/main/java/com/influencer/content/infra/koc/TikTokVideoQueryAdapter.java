package com.influencer.content.infra.koc;

import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * BIZ-5 — TikTok qua base {@link KocVideoAdapterSupport} (URL social chung).
 */
@Component
public class TikTokVideoQueryAdapter extends KocVideoAdapterSupport {

    public TikTokVideoQueryAdapter(@Value("${app.koc.base-url}") String kocBaseUrl,
                                   @Value("${app.koc.internal-secret}") String internalSecret) {
        super(PlatformType.TIKTOK, kocBaseUrl, internalSecret);
    }
}
