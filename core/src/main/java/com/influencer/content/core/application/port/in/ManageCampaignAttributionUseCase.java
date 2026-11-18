package com.influencer.content.core.application.port.in;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ManageCampaignAttributionUseCase {
    record OrderInput(String orderRef, String couponCode, BigDecimal amount, Instant orderedAt) {}
    record OrderImportResult(int line, String orderRef, String status, String attributionStatus,
                             UUID kocId, String error) {}
    record ImportBatchResult(int total, int imported, int duplicates, int errors,
                             List<OrderImportResult> results) {}
    record WebhookSecretResult(UUID businessId, String secret, Instant createdAt) {}
    record CostResult(UUID campaignId, UUID kocId, BigDecimal kocPaymentCost,
                      BigDecimal sampleCost, String currency) {}
    record Metrics(UUID postId, Integer views, Integer likes, Integer comments, Integer shares,
                   String anomalyStatus, List<String> anomalyReasons, Instant checkedAt) {}
    record KocRoi(UUID kocId, BigDecimal attributedRevenue, long attributedOrders,
                  BigDecimal cost, BigDecimal roi, long totalViews, long totalInteractions,
                  List<Metrics> latestMetrics, long reviewFlags) {}
    record CampaignRoi(UUID campaignId, BigDecimal attributedRevenue, BigDecimal unattributedRevenue,
                       long attributedOrders, long unattributedOrders, BigDecimal cost,
                       BigDecimal roi, String currency, List<KocRoi> kocs) {}

    ImportBatchResult importOrders(UUID businessId, UUID campaignId, List<OrderInput> orders, String source);
    OrderImportResult importWebhook(UUID businessId, String timestamp, String signature, byte[] rawBody);
    WebhookSecretResult rotateWebhookSecret(UUID businessId);
    CostResult upsertCost(UUID businessId, UUID campaignId, UUID kocId,
                          BigDecimal kocPaymentCost, BigDecimal sampleCost);
    CampaignRoi report(UUID businessId, UUID campaignId);
}
