package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ContentDraft;
import java.util.UUID;

public interface TikTokMediaUrlPort {
    record Media(String url, boolean photo) { }
    Media issue(UUID userId, ContentDraft draft);
}
