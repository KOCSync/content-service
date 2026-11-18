package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ComplianceCheck;

import java.util.List;
import java.util.UUID;

public interface ComplianceCheckRepositoryPort {

    List<ComplianceCheck> saveAll(List<ComplianceCheck> checks);

    List<ComplianceCheck> findByPostId(UUID postId);
}
