package com.influencer.content.attribution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.in.ManageCampaignAttributionUseCase.OrderInput;
import com.influencer.content.core.application.service.CampaignOpenGuard;
import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.infra.persistence.adapter.CampaignAttributionService;
import com.influencer.content.infra.persistence.entity.BusinessWebhookConfigJpaEntity;
import com.influencer.content.infra.persistence.entity.CampaignKocCostJpaEntity;
import com.influencer.content.infra.persistence.repository.BusinessWebhookConfigJpaRepository;
import com.influencer.content.infra.persistence.repository.CampaignCouponJpaRepository;
import com.influencer.content.infra.persistence.repository.CampaignKocCostJpaRepository;
import com.influencer.content.infra.persistence.repository.CampaignOrderJpaRepository;
import com.influencer.content.infra.persistence.repository.PostPerformanceSnapshotJpaRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Campaign đã dừng (CANCELLED): chặn nhập đơn hàng (CSV, webhook) và chi phí KOC; COMPLETED vẫn nhận. */
class CampaignAttributionStoppedCampaignTest {

    private static final Instant NOW = Instant.parse("2027-01-02T10:00:00Z");
    private static final UUID BUSINESS = UUID.randomUUID();
    private static final UUID CAMPAIGN = UUID.randomUUID();
    private static final UUID KOC = UUID.randomUUID();

    private final CampaignOrderJpaRepository orders = mock(CampaignOrderJpaRepository.class);
    private final CampaignCouponJpaRepository coupons = mock(CampaignCouponJpaRepository.class);
    private final CampaignKocCostJpaRepository costs = mock(CampaignKocCostJpaRepository.class);
    private final BusinessWebhookConfigJpaRepository webhooks = mock(BusinessWebhookConfigJpaRepository.class);
    private final PostPerformanceSnapshotJpaRepository snapshots = mock(PostPerformanceSnapshotJpaRepository.class);

    private CampaignAttributionService service(String campaignStatus) {
        // Kênh JWT (CSV, cost) và kênh internal (webhook) trả cùng trạng thái.
        return service(campaignStatus, campaignStatus);
    }

    private CampaignAttributionService service(String jwtStatus, String internalStatus) {
        return new CampaignAttributionService(orders, coupons, costs, webhooks, snapshots, log -> { },
                new ObjectMapper().findAndRegisterModules(), Clock.fixed(NOW, ZoneOffset.UTC),
                "test-master-key-only-for-unit-test", new CampaignOpenGuard(id -> jwtStatus), id -> internalStatus);
    }

    private static List<OrderInput> oneOrder() {
        return List.of(new OrderInput("ORD-1", null, new BigDecimal("100000"), NOW));
    }

    @Test
    void importCsv_campaignDaDung_422_khongGhiDon() {
        assertThatThrownBy(() -> service("CANCELLED").importOrders(BUSINESS, CAMPAIGN, oneOrder(), "CSV"))
                .isInstanceOf(CampaignClosedException.class)
                .hasMessage(CampaignOpenGuard.STOPPED_MESSAGE);
        verify(orders, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COMPLETED", "ACTIVE"})
    void importCsv_campaignKetThucBinhThuongHoacDangChay_vanNhanDon(String status) {
        var result = service(status).importOrders(BUSINESS, CAMPAIGN, oneOrder(), "CSV");

        assertThat(result.imported()).isEqualTo(1);
        verify(orders).saveAndFlush(any());
    }

    @Test
    void importCsv_khongDocDuocTrangThai_503() {
        assertThatThrownBy(() -> service(null).importOrders(BUSINESS, CAMPAIGN, oneOrder(), "CSV"))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void cost_campaignDaDung_422_khongLuu() {
        assertThatThrownBy(() -> service("CANCELLED").upsertCost(BUSINESS, CAMPAIGN, KOC, BigDecimal.TEN,
                BigDecimal.ONE)).isInstanceOf(CampaignClosedException.class);
        verify(costs, never()).save(any());
    }

    @Test
    void cost_campaignCompleted_vanLuu() {
        when(costs.findByBusinessIdAndCampaignIdAndKocId(BUSINESS, CAMPAIGN, KOC)).thenReturn(Optional.empty());

        service("COMPLETED").upsertCost(BUSINESS, CAMPAIGN, KOC, BigDecimal.TEN, BigDecimal.ONE);

        verify(costs).save(any(CampaignKocCostJpaEntity.class));
    }

    /** Webhook hợp lệ chữ ký: lỗi campaign đã dừng giữ nguyên 422, không bị đổi thành 400 "JSON không hợp lệ". */
    @Test
    void webhook_campaignDaDung_van422() throws Exception {
        // Webhook không có JWT: kênh JWT sẽ 403 nên phải đọc qua kênh internal.
        CampaignAttributionService svc = service(null, "CANCELLED");
        String[] signed = signedWebhook(svc, CAMPAIGN_BODY);
        assertThatThrownBy(() -> svc.importWebhook(BUSINESS, signed[0], signed[1], CAMPAIGN_BODY))
                .isInstanceOf(CampaignClosedException.class);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void webhook_campaignDangChay_docTrangThaiQuaInternal_ghiDon() throws Exception {
        // Kênh JWT null (không đọc được) — webhook vẫn chạy vì không dùng kênh này.
        CampaignAttributionService svc = service(null, "ACTIVE");
        String[] signed = signedWebhook(svc, CAMPAIGN_BODY);
        assertThat(svc.importWebhook(BUSINESS, signed[0], signed[1], CAMPAIGN_BODY).status()).isEqualTo("IMPORTED");
        verify(orders).saveAndFlush(any());
    }

    @Test
    void webhook_internalKhongTraLoi_503() throws Exception {
        CampaignAttributionService svc = service("ACTIVE", null);
        String[] signed = signedWebhook(svc, CAMPAIGN_BODY);
        assertThatThrownBy(() -> svc.importWebhook(BUSINESS, signed[0], signed[1], CAMPAIGN_BODY))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void webhook_campaignIdKhongTonTai_400() throws Exception {
        NotFoundStatuses notFound = new NotFoundStatuses();
        CampaignAttributionService svc = new CampaignAttributionService(orders, coupons, costs, webhooks, snapshots,
                log -> { }, new ObjectMapper().findAndRegisterModules(), Clock.fixed(NOW, ZoneOffset.UTC),
                "test-master-key-only-for-unit-test", new CampaignOpenGuard(id -> "ACTIVE"), notFound);
        String[] signed = signedWebhook(svc, CAMPAIGN_BODY);
        assertThatThrownBy(() -> svc.importWebhook(BUSINESS, signed[0], signed[1], CAMPAIGN_BODY))
                .isInstanceOf(com.influencer.content.core.domain.exception.BadRequestException.class)
                .hasMessage("campaign_id không tồn tại");
        verify(orders, never()).saveAndFlush(any());
    }

    /** campaign-service trả lời rõ "không có campaign này". */
    private static final class NotFoundStatuses
            implements com.influencer.content.core.application.port.out.CampaignInternalStatusPort {
        @Override public String requireStatus(UUID campaignId) {
            throw new AssertionError("webhook phải dùng findStatus");
        }
        @Override public Optional<String> findStatus(UUID campaignId) {
            return Optional.empty();
        }
    }

    @Test
    void webhook_bodyNull_400() throws Exception {
        CampaignAttributionService svc = service("ACTIVE");
        byte[] body = "null".getBytes(StandardCharsets.UTF_8);
        String[] signed = signedWebhook(svc, body);
        assertThatThrownBy(() -> svc.importWebhook(BUSINESS, signed[0], signed[1], body))
                .isInstanceOf(com.influencer.content.core.domain.exception.BadRequestException.class);
    }

    private static final byte[] CAMPAIGN_BODY = ("{\"campaign_id\":\"" + CAMPAIGN + "\",\"order_ref\":\"ORD-9\","
            + "\"amount\":100000,\"ordered_at\":\"2027-01-02T09:00:00Z\"}").getBytes(StandardCharsets.UTF_8);

    /** Tạo secret webhook rồi ký body: trả {timestamp, signature}. */
    private String[] signedWebhook(CampaignAttributionService svc, byte[] body) throws Exception {
        String secret = svc.rotateWebhookSecret(BUSINESS).secret();
        ArgumentCaptor<BusinessWebhookConfigJpaEntity> saved = ArgumentCaptor.forClass(BusinessWebhookConfigJpaEntity.class);
        verify(webhooks).save(saved.capture());
        when(webhooks.findById(BUSINESS)).thenReturn(Optional.of(saved.getValue()));
        String ts = String.valueOf(NOW.getEpochSecond());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update(ts.getBytes(StandardCharsets.UTF_8));
        mac.update((byte) '.');
        return new String[]{ts, HexFormat.of().formatHex(mac.doFinal(body))};
    }
}
