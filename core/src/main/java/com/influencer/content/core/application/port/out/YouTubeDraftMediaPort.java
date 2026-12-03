package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ContentDraft;

public interface YouTubeDraftMediaPort {
    /** Only an approved immutable draft is accepted; signed storage URLs never cross the UI. */
    byte[] read(ContentDraft draft, long offset, int length);
}
