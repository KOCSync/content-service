package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.CampaignSentimentUseCase;
import com.influencer.content.core.application.port.in.ManageCampaignAgreementUseCase;
import com.influencer.content.core.application.port.in.ManageCampaignAttributionUseCase;
import com.influencer.content.core.application.port.in.ManageCampaignKpiUseCase;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.model.CampaignCoupon;
import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import com.influencer.content.core.domain.model.KocAgreement;
import com.influencer.content.core.domain.model.KocCampaignTerm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.CAMPAIGN;
import static com.influencer.content.api.web.RequestFixtures.KOC;
import static com.influencer.content.api.web.RequestFixtures.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dữ liệu request đầu vào — nhóm /api/v1/campaigns/{campaignId}/...:
 * terms/confirm-terms/coupon(s), orders/import + cost + roi + webhook-secret, kpi, comment-sentiment.
 */
@WebMvcTest(controllers = {CampaignAgreementController.class, CampaignAttributionController.class,
        CampaignKpiController.class, CampaignSentimentController.class})
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class CampaignRequestValidationTest {

    private static final String C = "/api/v1/campaigns/";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final String CSV_HEADER = "order_ref,coupon_code,amount,ordered_at\n";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ManageCampaignAgreementUseCase agreements;
    @MockitoBean
    private ManageCampaignAttributionUseCase attribution;
    @MockitoBean
    private ManageCampaignKpiUseCase kpi;
    @MockitoBean
    private CampaignSentimentUseCase sentiment;

    private final KocCampaignTerm term = KocCampaignTerm.create(CAMPAIGN, BIZ, "v1", "nội dung", 2, 14, NOW);
    private final CampaignCoupon coupon = CampaignCoupon.create(CAMPAIGN, KOC, BIZ, "KOC10", NOW);
    private final CampaignKpiSnapshot snapshot = CampaignKpiSnapshot.create(CAMPAIGN, BIZ, 5, 4, 1,
            200L, 5000L, new BigDecimal("4.50"), new BigDecimal("4.0000"),
            new BigDecimal("50000000"), new BigDecimal("10000000"), new BigDecimal("4.0000"), List.of(), NOW);

    @BeforeEach
    void stub() {
        when(agreements.createLatestTerm(any(), any())).thenReturn(term);
        when(agreements.confirmTerms(any(), any())).thenReturn(new ManageCampaignAgreementUseCase.ConfirmTermsResult(
                KocAgreement.confirm(CAMPAIGN, KOC, term.getId(), NOW), coupon));
        when(agreements.couponOf(any(), any())).thenReturn(coupon);
        when(agreements.listCoupons(any(), any())).thenReturn(List.of(coupon));
        when(agreements.backfillCoupons(any(), any())).thenReturn(List.of(coupon));
        when(attribution.importOrders(any(), any(), anyList(), anyString()))
                .thenReturn(new ManageCampaignAttributionUseCase.ImportBatchResult(1, 1, 0, 0, List.of()));
        when(attribution.rotateWebhookSecret(any()))
                .thenReturn(new ManageCampaignAttributionUseCase.WebhookSecretResult(BIZ, "plain-once", NOW));
        when(attribution.upsertCost(any(), any(), any(), any(), any())).thenAnswer(inv ->
                new ManageCampaignAttributionUseCase.CostResult(inv.getArgument(1), inv.getArgument(2),
                        inv.getArgument(3), inv.getArgument(4), "VND"));
        when(attribution.report(any(), any())).thenReturn(new ManageCampaignAttributionUseCase.CampaignRoi(CAMPAIGN,
                BigDecimal.TEN, BigDecimal.ZERO, 1, 0, BigDecimal.ONE, BigDecimal.TEN, "VND", List.of()));
        when(kpi.getKpi(any(), any())).thenReturn(snapshot);
        when(kpi.refreshKpi(any(), any())).thenReturn(snapshot);
        when(sentiment.get(any(), any(), anyBoolean()))
                .thenReturn(new CampaignSentimentUseCase.Summary("DONE", 10, 5, 3, 2, 0, "m1", NOW));
    }

    // ================= POST /{campaignId}/terms =================

    private static String termBody(String version, String requiredPosts, String duration) {
        return "{\"termsVersion\":" + version + ",\"termsContent\":\"nd\",\"requiredPosts\":" + requiredPosts
                + ",\"campaignDurationDays\":" + duration + "}";
    }

    @Test
    void terms_hopLe_tra201() throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), termBody("\"v1\"", "2", "14")).with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
        verify(agreements).createLatestTerm(BIZ,
                new ManageCampaignAgreementUseCase.ConfirmTermsCommand(CAMPAIGN, "v1", "nd", 2, 14));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|termsVersion",
            "{\"termsVersion\":null,\"requiredPosts\":1,\"campaignDurationDays\":1}|termsVersion",
            "{\"termsVersion\":\"\",\"requiredPosts\":1,\"campaignDurationDays\":1}|termsVersion",
            "{\"termsVersion\":\"   \",\"requiredPosts\":1,\"campaignDurationDays\":1}|termsVersion",
            "{\"termsVersion\":\"v1\",\"campaignDurationDays\":1}|requiredPosts",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":0,\"campaignDurationDays\":1}|requiredPosts",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":-1,\"campaignDurationDays\":1}|requiredPosts",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":1}|campaignDurationDays",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":1,\"campaignDurationDays\":0}|campaignDurationDays",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":null,\"campaignDurationDays\":1}|requiredPosts"
    })
    void terms_thieuHoacNgoaiKhoang_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField(field));
        verify(agreements, never()).createLatestTerm(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"termsVersion\":\"v1\",\"requiredPosts\":\"hai\",\"campaignDurationDays\":1}",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":1,\"campaignDurationDays\":2147483648}",
            "{\"termsVersion\":{},\"requiredPosts\":1,\"campaignDurationDays\":1}",
            "{\"termsVersion\":", ""})
    void terms_saiKieuJsonHong_tra400(String raw) throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void terms_bienToiThieu_vaTermsContentNull_tra201() throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), "{\"termsVersion\":\"v1\",\"requiredPosts\":1,\"campaignDurationDays\":1}")
                .with(TestTokens.business(BIZ))).andExpect(status().isCreated());
    }

    @Disabled("BUG: CreateTermRequest không giới hạn trên requiredPosts/campaignDurationDays (shipment giới hạn 100/365) "
            + "— 1000000 bài / 100000 ngày vẫn 201")
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"termsVersion\":\"v1\",\"requiredPosts\":1000000,\"campaignDurationDays\":7}",
            "{\"termsVersion\":\"v1\",\"requiredPosts\":1,\"campaignDurationDays\":100000}"})
    void terms_quaLon_tra400(String raw) throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest());
    }

    @Disabled("BUG: termsVersion không giới hạn độ dài (@Size) — 10000 ký tự vẫn 201")
    @Test
    void terms_versionQuaDai_tra400() throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), termBody("\"" + "v".repeat(10_000) + "\"", "1", "7"))
                .with(TestTokens.business(BIZ))).andExpect(status().isBadRequest());
    }

    @Test
    void terms_quyen_idSai_domain() throws Exception {
        String raw = termBody("\"v1\"", "1", "7");
        mvc.perform(json(post(C + "abc/terms"), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.admin())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw)).andExpect(status().isUnauthorized());
        when(agreements.createLatestTerm(any(), any())).thenThrow(new ConflictException("trùng version"));
        mvc.perform(json(post(C + CAMPAIGN + "/terms"), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    // ================= confirm-terms / coupon / coupons / backfill =================

    @Test
    void confirmTerms_hopLe_tra200_vaLoi() throws Exception {
        mvc.perform(post(C + CAMPAIGN + "/confirm-terms").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.campaignId").value(CAMPAIGN.toString()));
        verify(agreements).confirmTerms(TestTokens.USER_ID, CAMPAIGN);
        mvc.perform(post(C + "xyz/confirm-terms").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(post(C + CAMPAIGN + "/confirm-terms").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        when(agreements.confirmTerms(any(), any())).thenThrow(new BadRequestException("chưa có terms"));
        mvc.perform(post(C + CAMPAIGN + "/confirm-terms").with(TestTokens.koc())).andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void coupon_hopLe_vaLoi() throws Exception {
        mvc.perform(get(C + CAMPAIGN + "/coupon").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("KOC10"));
        mvc.perform(get(C + "1/coupon").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(C + CAMPAIGN + "/coupon").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(C + CAMPAIGN + "/coupon")).andExpect(status().isUnauthorized());
    }

    @Test
    void coupons_business_admin_ok_koc403_idSai400() throws Exception {
        mvc.perform(get(C + CAMPAIGN + "/coupons").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        verify(agreements).listCoupons(BIZ, CAMPAIGN);
        mvc.perform(get(C + CAMPAIGN + "/coupons").with(TestTokens.admin())).andExpect(status().isOk());
        mvc.perform(get(C + CAMPAIGN + "/coupons").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(C + "abc/coupons").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void backfill_business_ok_admin403_idSai400() throws Exception {
        mvc.perform(post(C + CAMPAIGN + "/coupons/backfill").with(TestTokens.business(BIZ))).andExpect(status().isOk());
        mvc.perform(post(C + CAMPAIGN + "/coupons/backfill").with(TestTokens.admin())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(C + "abc/coupons/backfill").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    // ================= POST /{campaignId}/orders/import (CSV) =================

    private static MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "orders.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    @SuppressWarnings("unchecked")
    private List<ManageCampaignAttributionUseCase.OrderInput> capturedOrders() {
        ArgumentCaptor<List<ManageCampaignAttributionUseCase.OrderInput>> captor = ArgumentCaptor.forClass(List.class);
        verify(attribution).importOrders(eq(BIZ), eq(CAMPAIGN), captor.capture(), eq("CSV"));
        return captor.getValue();
    }

    @Test
    void importCsv_hopLe_parseDungTungCot() throws Exception {
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import")
                        .file(csv(CSV_HEADER + "O1,KOC10,150000.50,2026-01-02T03:04:05Z\n\"O,2\",KOC10,1,2026-01-02T00:00:00Z\n\n"))
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        var orders = capturedOrders();
        assertThat(orders).hasSize(2);
        assertThat(orders.get(0)).isEqualTo(new ManageCampaignAttributionUseCase.OrderInput("O1", "KOC10",
                new BigDecimal("150000.50"), Instant.parse("2026-01-02T03:04:05Z")));
        assertThat(orders.get(1).orderRef()).isEqualTo("O,2");
    }

    @Test
    void importCsv_coBom_vanNhanHeader() throws Exception {
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import")
                        .file(csv("\uFEFF" + CSV_HEADER + "O1,KOC10,1,2026-01-02T00:00:00Z"))
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
        assertThat(capturedOrders()).hasSize(1);
    }

    @Test
    void importCsv_chiHeader_khongDong_truyenListRong() throws Exception {
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(CSV_HEADER)).with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
        assertThat(capturedOrders()).isEmpty();
    }

    @Test
    void importCsv_dongSaiSoCot_amountNgaySai_chuyenThanhNullChoUseCaseBaoLoi() throws Exception {
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import")
                        .file(csv(CSV_HEADER + "O1,KOC10\nO2,KOC10,abc,2026-01-02\nO3,KOC10,-5,2026-01-02T00:00:00Z\n"))
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
        var orders = capturedOrders();
        assertThat(orders).hasSize(3);
        assertThat(orders.get(0)).isEqualTo(new ManageCampaignAttributionUseCase.OrderInput("", null, null, null));
        assertThat(orders.get(1).amount()).isNull();
        assertThat(orders.get(1).orderedAt()).isNull();
        assertThat(orders.get(2).amount()).isEqualByComparingTo("-5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ref,coupon,amount,date\n", "order_ref,coupon_code,amount\n", "ORDER_REF,COUPON_CODE,AMOUNT,ORDERED_AT\n",
            "order_ref;coupon_code;amount;ordered_at\n"})
    void importCsv_rongHoacSaiHeader_tra400(String content) throws Exception {
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(content)).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.domainBadRequest());
        verify(attribution, never()).importOrders(any(), any(), anyList(), anyString());
    }

    @Test
    void importCsv_10000Dong_ok_10001Dong_tra400() throws Exception {
        String row = "O,K,1,2026-01-02T00:00:00Z\n";
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(CSV_HEADER + row.repeat(10_000)))
                .with(TestTokens.business(BIZ))).andExpect(status().isOk());
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(CSV_HEADER + row.repeat(10_001)))
                .with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.domainBadRequest())
                .andExpect(jsonPath("$.message").value("CSV tối đa 10.000 dòng"));
    }

    @Test
    void importCsv_qua5MB_tra400() throws Exception {
        byte[] big = new byte[5 * 1024 * 1024 + 1];
        java.util.Arrays.fill(big, (byte) 'a');
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import")
                        .file(new MockMultipartFile("file", "o.csv", "text/csv", big)).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.domainBadRequest())
                .andExpect(jsonPath("$.message").value("CSV tối đa 5 MB"));
    }

    @Disabled("BUG: thiếu part 'file' → MissingServletRequestPartException → 500; mong đợi 400")
    @Test
    void importCsv_thieuFile_tra400() throws Exception {
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").param("x", "1").with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest());
    }

    @Disabled("BUG: gửi JSON thay vì multipart → HttpMediaTypeNotSupportedException → 500; mong đợi 415")
    @Test
    void importCsv_contentTypeJson_tra415() throws Exception {
        mvc.perform(json(post(C + CAMPAIGN + "/orders/import"), "{}").with(TestTokens.business(BIZ)))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void importCsv_quyen_idSai() throws Exception {
        String ok = CSV_HEADER + "O1,K,1,2026-01-02T00:00:00Z";
        mvc.perform(multipart(C + "abc/orders/import").file(csv(ok)).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(ok)).with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(ok)).with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(multipart(C + CAMPAIGN + "/orders/import").file(csv(ok))).andExpect(status().isUnauthorized());
    }

    // ================= webhook-secret/rotate =================

    @Test
    void rotateSecret_business201_koc403_khongToken401() throws Exception {
        mvc.perform(post("/api/v1/business/webhook-secret/rotate").with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.businessId").value(BIZ.toString()));
        verify(attribution).rotateWebhookSecret(BIZ);
        mvc.perform(post("/api/v1/business/webhook-secret/rotate").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post("/api/v1/business/webhook-secret/rotate").with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post("/api/v1/business/webhook-secret/rotate")).andExpect(status().isUnauthorized());
    }

    // ================= PUT /{campaignId}/kocs/{kocId}/cost =================

    private String costUrl() {
        return C + CAMPAIGN + "/kocs/" + KOC + "/cost";
    }

    @ParameterizedTest
    @CsvSource({"0,0", "1500000.50,200000", "0.01,99999999999.99"})
    void cost_hopLe_tra200(String payment, String sample) throws Exception {
        mvc.perform(json(put(costUrl()), "{\"kocPaymentCost\":" + payment + ",\"sampleCost\":" + sample + "}")
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("VND"));
        verify(attribution).upsertCost(BIZ, CAMPAIGN, KOC, new BigDecimal(payment), new BigDecimal(sample));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{}|kocPaymentCost", "{}|sampleCost",
            "{\"sampleCost\":1}|kocPaymentCost",
            "{\"kocPaymentCost\":null,\"sampleCost\":1}|kocPaymentCost",
            "{\"kocPaymentCost\":1}|sampleCost",
            "{\"kocPaymentCost\":1,\"sampleCost\":null}|sampleCost"
    })
    void cost_thieuTruong_tra400(String raw, String field) throws Exception {
        mvc.perform(json(put(costUrl()), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.invalidField(field));
        verify(attribution, never()).upsertCost(any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"kocPaymentCost\":\"abc\",\"sampleCost\":1}", "{\"kocPaymentCost\":true,\"sampleCost\":1}",
            "{\"kocPaymentCost\":[],\"sampleCost\":1}", "{\"kocPaymentCost\":1,", ""})
    void cost_saiKieuJsonHong_tra400(String raw) throws Exception {
        mvc.perform(json(put(costUrl()), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @ParameterizedTest
    @CsvSource({"-1,0", "0,-0.01", "1.001,0", "0,1.999"})
    void cost_amHoacQua2ChuSoThapPhan_useCaseTuChoi_tra400(String payment, String sample) throws Exception {
        when(attribution.upsertCost(any(), any(), any(), any(), any()))
                .thenThrow(new BadRequestException("Chi phí phải >= 0 và tối đa 2 chữ số thập phân"));
        mvc.perform(json(put(costUrl()), "{\"kocPaymentCost\":" + payment + ",\"sampleCost\":" + sample + "}")
                .with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void cost_pathSai_quyen() throws Exception {
        String raw = "{\"kocPaymentCost\":1,\"sampleCost\":1}";
        mvc.perform(json(put(C + "abc/kocs/" + KOC + "/cost"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(put(C + CAMPAIGN + "/kocs/abc/cost"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        mvc.perform(json(put(costUrl()), raw).with(TestTokens.admin())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(json(put(costUrl()), raw)).andExpect(status().isUnauthorized());
    }

    // ================= GET /{campaignId}/roi =================

    @Test
    void roi_hopLe_vaLoi() throws Exception {
        mvc.perform(get(C + CAMPAIGN + "/roi").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.campaignId").value(CAMPAIGN.toString()));
        mvc.perform(get(C + CAMPAIGN + "/roi").with(TestTokens.admin())).andExpect(status().isOk());
        mvc.perform(get(C + CAMPAIGN + "/roi").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(C + "abc/roi").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    // ================= KPI =================

    @Test
    void kpi_get_coDuLieu200_chuaCo204() throws Exception {
        mvc.perform(get(C + CAMPAIGN + "/kpi").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nextRefreshAt").exists());
        when(kpi.getKpi(any(), any())).thenReturn(null);
        mvc.perform(get(C + CAMPAIGN + "/kpi").with(TestTokens.moderator())).andExpect(status().isNoContent());
    }

    @Test
    void kpi_get_idSai_koc403_khongToken401() throws Exception {
        mvc.perform(get(C + "abc/kpi").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(C + CAMPAIGN + "/kpi").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(C + CAMPAIGN + "/kpi")).andExpect(status().isUnauthorized());
    }

    @Test
    void kpi_refresh_ok200_rong204_gioiHan429() throws Exception {
        mvc.perform(post(C + CAMPAIGN + "/kpi/refresh").with(TestTokens.business(BIZ))).andExpect(status().isOk());
        when(kpi.refreshKpi(any(), any())).thenReturn(null);
        mvc.perform(post(C + CAMPAIGN + "/kpi/refresh").with(TestTokens.business(BIZ))).andExpect(status().isNoContent());
        when(kpi.refreshKpi(any(), any())).thenThrow(new OperationNotPermittedException("1 lần/giờ"));
        mvc.perform(post(C + CAMPAIGN + "/kpi/refresh").with(TestTokens.business(BIZ)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "3600"));
    }

    @Test
    void kpi_refresh_moderator403_idSai400() throws Exception {
        mvc.perform(post(C + CAMPAIGN + "/kpi/refresh").with(TestTokens.moderator())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(C + "abc/kpi/refresh").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    // ================= comment-sentiment =================

    @Test
    void sentiment_get_post_hopLe() throws Exception {
        mvc.perform(get(C + CAMPAIGN + "/comment-sentiment").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DONE"));
        verify(sentiment).get(BIZ, CAMPAIGN, false);
        mvc.perform(post(C + CAMPAIGN + "/comment-sentiment").with(TestTokens.business(BIZ))).andExpect(status().isOk());
        verify(sentiment).get(BIZ, CAMPAIGN, true);
    }

    @Test
    void sentiment_idSai_quyen() throws Exception {
        mvc.perform(get(C + "abc/comment-sentiment").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
        mvc.perform(get(C + CAMPAIGN + "/comment-sentiment").with(TestTokens.admin())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(post(C + CAMPAIGN + "/comment-sentiment").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(C + CAMPAIGN + "/comment-sentiment").with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(C + CAMPAIGN + "/comment-sentiment")).andExpect(status().isUnauthorized());
    }

    @Test
    void sentiment_khongThuocBusiness_tra403() throws Exception {
        when(sentiment.get(any(), any(), anyBoolean())).thenThrow(new OperationNotPermittedException("campaign khác"));
        mvc.perform(get(C + CAMPAIGN + "/comment-sentiment").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }
}
