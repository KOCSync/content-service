package com.influencer.content.core.application.port.out;

import java.math.BigDecimal;
import java.util.UUID;

/** Truy vấn doanh thu và chi phí của campaign — dùng cho KPI snapshot. */
public interface CampaignFinancePort {

    record FinanceSummary(BigDecimal totalAttributedRevenue, BigDecimal totalCost) {

        public static final FinanceSummary EMPTY =
                new FinanceSummary(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    FinanceSummary financeOf(UUID campaignId, UUID businessId);
}