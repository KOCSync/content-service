package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.CampaignFinancePort;
import com.influencer.content.infra.persistence.repository.CampaignKocCostJpaRepository;
import com.influencer.content.infra.persistence.repository.CampaignOrderJpaRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component
public class CampaignFinanceAdapter implements CampaignFinancePort {

    private final CampaignKocCostJpaRepository costs;
    private final CampaignOrderJpaRepository orders;

    public CampaignFinanceAdapter(CampaignKocCostJpaRepository costs,
                                  CampaignOrderJpaRepository orders) {
        this.costs = costs;
        this.orders = orders;
    }

    @Override
    public FinanceSummary financeOf(UUID campaignId, UUID businessId) {
        BigDecimal totalCost = costs.findByCampaignId(campaignId).stream()
                .map(c -> c.kocPaymentCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        totalCost = totalCost.add(costs.findByCampaignId(campaignId).stream()
                .map(c -> c.sampleCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal totalRevenue = orders.findByCampaignId(campaignId).stream()
                .filter(o -> o.attributionStatus != null
                        && o.attributionStatus.equals("ATTRIBUTED"))
                .map(o -> o.amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new FinanceSummary(totalRevenue, totalCost);
    }
}