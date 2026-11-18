package com.influencer.content.infra.koc;

import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * BIZ-5 (multi-platform) — Instagram qua base {@link KocVideoAdapterSupport}
 * (koc-service gọi Instagram Graph bằng OAuth token đã linked — chỉ với
 * Business/Creator Account + link Facebook Page).
 */
@Component
public class InstagramVideoQueryAdapter extends KocVideoAdapterSupport {

    public InstagramVideoQueryAdapter(@Value("${app.koc.base-url}") String kocBaseUrl,
                                      @Value("${app.koc.internal-secret}") String internalSecret) {
        super(PlatformType.INSTAGRAM, kocBaseUrl, internalSecret);
    }
}
