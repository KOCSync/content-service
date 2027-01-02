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
        return new CampaignAttributionService(orders, coupons, costs, webhooks, snapshots, log -> { },
                new ObjectMapper().findAndRegisterModules(), Clock.fixed(NOW, ZoneOffset.UTC),
                "test-master-key-only-for-unit-test", new CampaignOpenGuard(id -> campaignStatus));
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
        CampaignAttributionService svc = service("CANCELLED");
        String secret = svc.rotateWebhookSecret(BUSINESS).secret();
        ArgumentCaptor<BusinessWebhookConfigJpaEntity> saved = ArgumentCaptor.forClass(BusinessWebhookConfigJpaEntity.class);
        verify(webhooks).save(saved.capture());
        when(webhooks.findById(BUSINESS)).thenReturn(Optional.of(saved.getValue()));
        byte[] body = ("{\"campaign_id\":\"" + CAMPAIGN + "\",\"order_ref\":\"ORD-9\",\"amount\":100000,"
                + "\"ordered_at\":\"2027-01-02T09:00:00Z\"}").getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(NOW.getEpochSecond());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        mac.update(ts.getBytes(StandardCharsets.UTF_8));
        mac.update((byte) '.');
        String sig = HexFormat.of().formatHex(mac.doFinal(body));

        assertThatThrownBy(() -> svc.importWebhook(BUSINESS, ts, sig, body))
                .isInstanceOf(CampaignClosedException.class);
        verify(orders, never()).saveAndFlush(any());
    }
}
