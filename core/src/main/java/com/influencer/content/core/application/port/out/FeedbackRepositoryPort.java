package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.DraftFeedback;

import java.util.List;
import java.util.UUID;

public interface FeedbackRepositoryPort {

    DraftFeedback save(DraftFeedback feedback);

    List<DraftFeedback> findByDraftId(UUID draftId);
}
