package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageShipmentUseCase;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.ShipmentNotFoundException;
import com.influencer.content.core.domain.model.PublishingObligation;
import com.influencer.content.core.domain.model.SampleShipment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.CAMPAIGN;
import static com.influencer.content.api.web.RequestFixtures.ID;
import static com.influencer.content.api.web.RequestFixtures.KOC;
import static com.influencer.content.api.web.RequestFixtures.chars;
import static com.influencer.content.api.web.RequestFixtures.json;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dữ liệu request đầu vào — /api/v1/sample-shipments và /api/v1/obligations. */
@WebMvcTest(controllers = {ShipmentController.class, ObligationController.class})
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class ShipmentRequestValidationTest {

    private static final String URL = "/api/v1/sample-shipments";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ManageShipmentUseCase useCase;

    private final SampleShipment shipment =
            SampleShipment.create(CAMPAIGN, BIZ, KOC, "Son moi", "https://shop.tiktok.com/view/product/1", 1, 7, NOW);
    private final PublishingObligation obligation = PublishingObligation.create(ID, CAMPAIGN, KOC, 1, 7, NOW);

    @BeforeEach
    void stub() {
        when(useCase.create(any(), any())).thenReturn(shipment);
        when(useCase.ship(any(), any(), any())).thenReturn(shipment);
        when(useCase.deliver(any(), anyBoolean(), any())).thenReturn(shipment);
        when(useCase.getById(any(), any())).thenReturn(shipment);
        when(useCase.list(any(), any())).thenReturn(List.of(shipment));
        when(useCase.listMineShipments(any())).thenReturn(List.of(shipment));
        when(useCase.listMine(any())).thenReturn(List.of(obligation));
        when(useCase.getObligation(any(), anyBoolean(), any(), any())).thenReturn(obligation);
    }

    private static String body(String extra) {
        return "{\"campaignId\":\"" + CAMPAIGN + "\",\"kocId\":\"" + KOC + "\",\"productName\":\"Son\"" + extra + "}";
    }

    // ---------- POST /sample-shipments ----------

    @Test
    void create_hopLeDayDu_tra201() throws Exception {
        mvc.perform(json(post(URL), body(",\"requiredPosts\":2,\"campaignDurationDays\":30,"
                        + "\"productUrl\":\"https://shop.tiktok.com/view/product/1\"")).with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(shipment.getId().toString()))
                .andExpect(jsonPath("$.status").exists());
        verify(useCase).create(eq(BIZ), eq(new ManageShipmentUseCase.CreateCommand(CAMPAIGN, KOC, "Son", 2, 30,
                "https://shop.tiktok.com/view/product/1")));
    }

    @Test
    void create_chiTruongBatBuoc_optionalNull_tra201() throws Exception {
        mvc.perform(json(post(URL), body("")).with(TestTokens.business(BIZ))).andExpect(status().isCreated());
        verify(useCase).create(eq(BIZ), argThat(c -> c.requiredPosts() == null
                && c.campaignDurationDays() == null && c.productUrl() == null));
    }

    @Test
    void create_khongBody_tra400() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void create_bodyRong_tra400LietKeTruong() throws Exception {
        mvc.perform(json(post(URL), "{}").with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQ_001"))
                .andExpect(jsonPath("$.errors.campaignId").exists())
                .andExpect(jsonPath("$.errors.kocId").exists())
                .andExpect(jsonPath("$.errors.productName").exists());
        verify(useCase, never()).create(any(), any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"S\"}|campaignId",
            "{\"campaignId\":null,\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"S\"}|campaignId",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"productName\":\"S\"}|kocId",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":null,\"productName\":\"S\"}|kocId",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\"}|productName",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"\"}|productName",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"   \"}|productName"
    })
    void create_thieuHoacRongTungTruong_tra400(String raw, String field) throws Exception {
        mvc.perform(json(post(URL), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField(field));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"campaignId\":\"abc\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"S\"}",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"123\",\"productName\":\"S\"}",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"S\",\"requiredPosts\":\"hai\"}",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"S\",\"campaignDurationDays\":[]}",
            "{\"campaignId\":\"00000000-0000-0000-0000-0000000000c1\",\"kocId\":\"00000000-0000-0000-0000-0000000000d1\",\"productName\":\"S\",\"requiredPosts\":99999999999}",
            "{\"campaignId\":",
            "xyz"
    })
    void create_saiKieuUuidJsonHong_tra400Req002(String raw) throws Exception {
        mvc.perform(json(post(URL), raw).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
        verify(useCase, never()).create(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"requiredPosts,0", "requiredPosts,-1", "requiredPosts,101",
            "campaignDurationDays,0", "campaignDurationDays,-5", "campaignDurationDays,366"})
    void create_ngoaiKhoang_tra400(String field, int value) throws Exception {
        mvc.perform(json(post(URL), body(",\"" + field + "\":" + value)).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField(field));
    }

    @ParameterizedTest
    @CsvSource({"requiredPosts,1", "requiredPosts,100", "campaignDurationDays,1", "campaignDurationDays,365"})
    void create_bienHopLe_tra201(String field, int value) throws Exception {
        mvc.perform(json(post(URL), body(",\"" + field + "\":" + value)).with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
    }

    @Test
    void create_productName256_tra400() throws Exception {
        mvc.perform(json(post(URL), "{\"campaignId\":\"" + CAMPAIGN + "\",\"kocId\":\"" + KOC
                        + "\",\"productName\":\"" + chars(256) + "\"}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("productName"));
    }

    @Test
    void create_productUrl500_tra201_501_tra400() throws Exception {
        mvc.perform(json(post(URL), body(",\"productUrl\":\"https://x/" + chars(490) + "\""))
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
        mvc.perform(json(post(URL), body(",\"productUrl\":\"https://x/" + chars(491) + "\""))
                        .with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("productUrl"));
    }

    @Disabled("BUG: productUrl không validate định dạng URL — chuỗi 'javascript:alert(1)' / 'khong-phai-url' vẫn 201")
    @ParameterizedTest
    @ValueSource(strings = {"khong-phai-url", "javascript:alert(1)", "ftp://shop/x"})
    void create_productUrlSaiDinhDang_tra400(String url) throws Exception {
        mvc.perform(json(post(URL), body(",\"productUrl\":\"" + url + "\"")).with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_khongToken_tra401() throws Exception {
        mvc.perform(json(post(URL), body(""))).andExpect(status().isUnauthorized());
    }

    @Test
    void create_koc_tra403() throws Exception {
        mvc.perform(json(post(URL), body("")).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void create_hetTonKho_tra409() throws Exception {
        when(useCase.create(any(), any())).thenThrow(new ConflictException("hết tồn kho"));
        mvc.perform(json(post(URL), body("")).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void create_kocChuaThamGia_tra400Req003() throws Exception {
        when(useCase.create(any(), any())).thenThrow(new BadRequestException("KOC chưa tham gia"));
        mvc.perform(json(post(URL), body("")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    // ---------- GET list / mine / {id} ----------

    @Test
    void list_hopLe_tra200() throws Exception {
        mvc.perform(get(URL).param("campaignId", CAMPAIGN.toString()).with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        verify(useCase).list(BIZ, CAMPAIGN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1"})
    void list_campaignIdSai_tra400(String v) throws Exception {
        mvc.perform(get(URL).param("campaignId", v).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void mine_koc_tra200_business_tra403_khongToken_tra401() throws Exception {
        mvc.perform(get(URL + "/mine").with(TestTokens.koc())).andExpect(status().isOk());
        mvc.perform(get(URL + "/mine").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get(URL + "/mine")).andExpect(status().isUnauthorized());
    }

    @Test
    void getById_hopLe_tra200() throws Exception {
        mvc.perform(get(URL + "/" + ID).with(TestTokens.business(BIZ))).andExpect(status().isOk());
        verify(useCase).getById(BIZ, ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void getById_idSai_tra400(String v) throws Exception {
        mvc.perform(get(URL + "/" + v).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void getById_khongThay_tra404() throws Exception {
        when(useCase.getById(any(), any())).thenThrow(new ShipmentNotFoundException("không thấy"));
        mvc.perform(get(URL + "/" + ID).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void getById_koc_tra403() throws Exception {
        mvc.perform(get(URL + "/" + ID).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- PUT /{id}/ship ----------

    @Test
    void ship_coTracking_tra200() throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/ship"), "{\"trackingNo\":\"VN1\"}").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
        verify(useCase).ship(BIZ, ID, "VN1");
    }

    @Test
    void ship_khongBody_trackingNull_tra200() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/ship").with(TestTokens.business(BIZ))).andExpect(status().isOk());
        verify(useCase).ship(eq(BIZ), eq(ID), isNull());
    }

    @Test
    void ship_bodyRong_tra200() throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/ship"), "{}").with(TestTokens.business(BIZ))).andExpect(status().isOk());
    }

    @Test
    void ship_tracking255_tra200() throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/ship"), "{\"trackingNo\":\"" + chars(255) + "\"}")
                .with(TestTokens.business(BIZ))).andExpect(status().isOk());
    }

    @Disabled("BUG: ShipShipmentRequest có @Size(max=255) nhưng controller thiếu @Valid — trackingNo 256 ký tự vẫn 200")
    @Test
    void ship_tracking256_tra400() throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/ship"), "{\"trackingNo\":\"" + chars(256) + "\"}")
                .with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.invalidField("trackingNo"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"trackingNo\":", "{\"trackingNo\":{}}", "[1]"})
    void ship_jsonHongSaiKieu_tra400(String raw) throws Exception {
        mvc.perform(json(put(URL + "/" + ID + "/ship"), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void ship_idSai_tra400() throws Exception {
        mvc.perform(put(URL + "/abc/ship").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void ship_saiTrangThai_tra409() throws Exception {
        when(useCase.ship(any(), any(), any())).thenThrow(new ConflictException("không còn PENDING"));
        mvc.perform(put(URL + "/" + ID + "/ship").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void ship_koc_tra403() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/ship").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- PUT /{id}/cancel, /{id}/deliver ----------

    @Test
    void cancel_hopLe_tra204() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/cancel").with(TestTokens.business(BIZ))).andExpect(status().isNoContent());
    }

    @Test
    void cancel_idSai_khongThay_saiTrangThai() throws Exception {
        mvc.perform(put(URL + "/xyz/cancel").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
        doThrow(new ShipmentNotFoundException("x")).when(useCase).cancel(any(), any());
        mvc.perform(put(URL + "/" + ID + "/cancel").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.notFound());
        doThrow(new ConflictException("x")).when(useCase).cancel(any(), any());
        mvc.perform(put(URL + "/" + ID + "/cancel").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void cancel_koc_tra403_khongToken_tra401() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/cancel").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(put(URL + "/" + ID + "/cancel")).andExpect(status().isUnauthorized());
    }

    @Test
    void deliver_koc_tra200() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/deliver").with(TestTokens.koc())).andExpect(status().isOk());
        verify(useCase).deliver(TestTokens.USER_ID, false, ID);
    }

    @Test
    void deliver_idSai_khongPhaiChu_saiTrangThai() throws Exception {
        mvc.perform(put(URL + "/1/deliver").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        when(useCase.deliver(any(), anyBoolean(), any())).thenThrow(new OperationNotPermittedException("không phải chủ"));
        mvc.perform(put(URL + "/" + ID + "/deliver").with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void deliver_chuaShip_tra409() throws Exception {
        when(useCase.deliver(any(), anyBoolean(), any())).thenThrow(new ConflictException("chưa SHIPPED"));
        mvc.perform(put(URL + "/" + ID + "/deliver").with(TestTokens.koc())).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void deliver_business_tra403() throws Exception {
        mvc.perform(put(URL + "/" + ID + "/deliver").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- /api/v1/obligations ----------

    @Test
    void obligationsMine_koc_tra200() throws Exception {
        mvc.perform(get("/api/v1/obligations/mine").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void obligationsMine_business_tra403_khongToken_tra401() throws Exception {
        mvc.perform(get("/api/v1/obligations/mine").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get("/api/v1/obligations/mine")).andExpect(status().isUnauthorized());
    }

    @Test
    void obligationById_hopLe_tra200() throws Exception {
        mvc.perform(get("/api/v1/obligations/" + ID).with(TestTokens.business(BIZ))).andExpect(status().isOk());
        verify(useCase).getObligation(TestTokens.USER_ID, false, BIZ, ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123"})
    void obligationById_idSai_tra400(String v) throws Exception {
        mvc.perform(get("/api/v1/obligations/" + v).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void obligationById_khongThay_tra404_moderator_tra403() throws Exception {
        when(useCase.getObligation(any(), anyBoolean(), any(), any()))
                .thenThrow(new ShipmentNotFoundException("không thấy"));
        mvc.perform(get("/api/v1/obligations/" + ID).with(TestTokens.koc())).andExpectAll(RequestFixtures.notFound());
        mvc.perform(get("/api/v1/obligations/" + ID).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.forbidden());
    }
}
