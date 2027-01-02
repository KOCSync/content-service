package com.influencer.content.core.application.service;

import com.influencer.content.core.application.port.out.CampaignStatusPort;
import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Chặn thao tác ghi nội dung khi campaign đã dừng / kết thúc.
 *
 * <p>Gọi TRƯỚC các kiểm nghiệp vụ khác (chỉ sau khi đã tìm ra campaign của bản nháp / bài đăng và
 * chủ sở hữu). campaign-service lỗi / timeout → không cho qua (503). Chỉ dùng cho thao tác do người
 * dùng gọi; thao tác chỉ đọc và job đo KPI / đồng bộ số liệu không đi qua đây.</p>
 */
public final class CampaignOpenGuard {

    public static final String CLOSED_MESSAGE = "Chiến dịch đã dừng/kết thúc";

    private static final Set<String> CLOSED = Set.of("CANCELLED", "COMPLETED");

    /** Không kiểm — chỉ cho constructor cũ dùng trong test. Bean chạy thật luôn truyền guard thật. */
    static final CampaignOpenGuard UNCHECKED = new CampaignOpenGuard();

    private final CampaignStatusPort statuses;

    public CampaignOpenGuard(CampaignStatusPort statuses) {
        this.statuses = Objects.requireNonNull(statuses, "statuses");
    }

    private CampaignOpenGuard() {
        this.statuses = null;
    }

    public void assertOpen(UUID campaignId) {
        if (statuses == null) {
            return;
        }
        String status = statuses.requireStatus(campaignId);
        if (status == null || status.isBlank()) {
            throw new VerificationTemporarilyUnavailableException("Chưa kiểm tra được trạng thái chiến dịch", null);
        }
        if (CLOSED.contains(status.trim().toUpperCase(Locale.ROOT))) {
            throw new CampaignClosedException(CLOSED_MESSAGE);
        }
    }
}
