package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.ContentAuditLog;

public interface ContentAuditLogPort {
    void append(ContentAuditLog log);
}