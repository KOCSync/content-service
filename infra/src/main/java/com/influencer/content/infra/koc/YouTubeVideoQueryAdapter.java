package com.influencer.content.infra.koc;

import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class YouTubeVideoQueryAdapter extends KocVideoAdapterSupport {
    public YouTubeVideoQueryAdapter(@Value("${app.koc.base-url}") String base,
            @Value("${app.koc.internal-secret}") String secret) { super(PlatformType.YOUTUBE, base, secret); }
}
