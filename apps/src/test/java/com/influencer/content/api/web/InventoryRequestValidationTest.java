package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.ManageInventoryUseCase;
import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.InventoryNotFoundException;
import com.influencer.content.core.domain.model.ProductInventory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import static com.influencer.content.api.web.RequestFixtures.chars;
import static com.influencer.content.api.web.RequestFixtures.json;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dữ liệu request đầu vào — /api/v1/inventories (POST, GET, PUT /{id}, DELETE /{id}). */
@WebMvcTest(controllers = InventoryController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class InventoryRequestValidationTest {

    private static final String URL = "/api/v1/inventories";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ManageInventoryUseCase useCase;

    private final ProductInventory inventory =
            ProductInventory.create(CAMPAIGN, BIZ, "Son moi", 10, Instant.parse("2026-01-01T00:00:00Z"));

    @BeforeEach
    void stub() {
        when(useCase.create(any(), any())).thenReturn(inventory);
        when(useCase.update(any(), any(), any())).thenReturn(inventory);
        when(useCase.list(any(), any())).thenReturn(List.of(inventory));
    }

    private static String body(String campaignId, String productName, String totalQuantity) {
        return "{\"campaignId\":" + campaignId + ",\"productName\":" + productName
                + ",\"totalQuantity\":" + totalQuantity + "}";
    }

    private static String validBody() {
        return body("\"" + CAMPAIGN + "\"", "\"Son moi\"", "10");
    }

    // ---------- POST /inventories ----------

    @Test
    void create_hopLe_tra201VaShape() throws Exception {
        mvc.perform(json(post(URL), validBody()).with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(inventory.getId().toString()))
                .andExpect(jsonPath("$.campaignId").value(CAMPAIGN.toString()))
                .andExpect(jsonPath("$.productName").value("Son moi"))
                .andExpect(jsonPath("$.totalQuantity").value(10))
                .andExpect(jsonPath("$.availableQuantity").value(10));
        verify(useCase).create(eq(BIZ), eq(new ManageInventoryUseCase.CreateCommand(CAMPAIGN, "Son moi", 10)));
    }

    @Test
    void create_admin_hopLe_tra201() throws Exception {
        mvc.perform(json(post(URL), validBody()).with(TestTokens.admin()))
                .andExpect(status().isCreated());
    }

    @Test
    void create_khongCoBody_tra400Req002() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        verify(useCase, never()).create(any(), any());
    }

    @Test
    void create_bodyRong_tra400VaLietKeDuTruongBatBuoc() throws Exception {
        mvc.perform(json(post(URL), "{}").with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REQ_001"))
                .andExpect(jsonPath("$.errors.campaignId").exists())
                .andExpect(jsonPath("$.errors.productName").exists())
                .andExpect(jsonPath("$.errors.totalQuantity").exists());
        verify(useCase, never()).create(any(), any());
    }

    @Test
    void create_thieuCampaignId_tra400() throws Exception {
        mvc.perform(json(post(URL), "{\"productName\":\"Son\",\"totalQuantity\":1}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("campaignId"));
    }

    @Test
    void create_campaignIdNull_tra400() throws Exception {
        mvc.perform(json(post(URL), body("null", "\"Son\"", "1")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("campaignId"));
    }

    @Test
    void create_thieuProductName_tra400() throws Exception {
        mvc.perform(json(post(URL), "{\"campaignId\":\"" + CAMPAIGN + "\",\"totalQuantity\":1}")
                        .with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("productName"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"\"", "\"   \"", "\"\\t\\n\""})
    void create_productNameRongHoacToanKhoangTrang_tra400(String productName) throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", productName, "1")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("productName"));
    }

    @Test
    void create_thieuTotalQuantity_tra400() throws Exception {
        mvc.perform(json(post(URL), "{\"campaignId\":\"" + CAMPAIGN + "\",\"productName\":\"Son\"}")
                        .with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("totalQuantity"));
    }

    @Test
    void create_totalQuantityNull_tra400() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son\"", "null")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("totalQuantity"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{\"campaignId\":", "not json", "[1,2]", "{\"campaignId\":\"x\",}"})
    void create_jsonHong_tra400Req002(String raw) throws Exception {
        mvc.perform(json(post(URL), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        verify(useCase, never()).create(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "\"123\"", "\"00000000-0000-0000-0000\"", "123", "true"})
    void create_campaignIdSaiUuid_tra400Req002(String campaignId) throws Exception {
        mvc.perform(json(post(URL), body(campaignId, "\"Son\"", "1")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "true", "{}", "[]", "2147483648", "-2147483649", "99999999999999999999"})
    void create_totalQuantitySaiKieuHoacTranInt_tra400Req002(String totalQuantity) throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son\"", totalQuantity))
                        .with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void create_totalQuantityChuoiRong_coiNhuNull_tra400Req001() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son\"", "\"\"")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("totalQuantity"));
    }

    @Test
    void create_productNameSaiKieuObject_tra400Req002() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "{\"a\":1}", "1")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    /** Số/boolean vào field String → 400 (không tự đổi 123 thành "123"). */
    @ParameterizedTest
    @ValueSource(strings = {"123", "0", "1.5", "true", "false"})
    void create_productNameLaSoHoacBool_tra400Req002(String productName) throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", productName, "1")).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
        verify(useCase, never()).create(any(), any());
    }

    /** Chiều chuỗi → số giữ nguyên: "10" vào field int vẫn nhận (FE/mobile đang gửi kiểu này). */
    @Test
    void create_totalQuantityLaChuoiSo_vanNhan201() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son moi\"", "\"10\"")).with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
    }

    /** Chuỗi chứa chữ số vào field String vẫn hợp lệ. */
    @Test
    void create_productNameLaChuoiChuSo_vanNhan201() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"123\"", "1")).with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
    }

    @Test
    void create_totalQuantityThapPhan_tra400() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son\"", "1.5")).with(TestTokens.business(BIZ)))
                .andExpect(status().isBadRequest());
        verify(useCase, never()).create(any(), any());
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, -100, Integer.MIN_VALUE})
    void create_totalQuantityAm_tra400(int qty) throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son\"", String.valueOf(qty)))
                        .with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("totalQuantity"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, Integer.MAX_VALUE})
    void create_totalQuantityBien_tra201(int qty) throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"Son\"", String.valueOf(qty)))
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
    }

    @Test
    void create_productName255KyTu_tra201() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"" + chars(255) + "\"", "1"))
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
    }

    @Test
    void create_productName256KyTu_tra400() throws Exception {
        mvc.perform(json(post(URL), body("\"" + CAMPAIGN + "\"", "\"" + chars(256) + "\"", "1"))
                        .with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("productName"));
    }

    @Test
    void create_truongLaBoQua_tra201() throws Exception {
        mvc.perform(json(post(URL), "{\"campaignId\":\"" + CAMPAIGN
                        + "\",\"productName\":\"Son\",\"totalQuantity\":1,\"unknown\":\"x\"}")
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isCreated());
    }

    @Test
    void create_khongToken_tra401() throws Exception {
        mvc.perform(json(post(URL), validBody())).andExpect(status().isUnauthorized());
    }

    @Test
    void create_koc_tra403() throws Exception {
        mvc.perform(json(post(URL), validBody()).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void create_moderator_tra403() throws Exception {
        mvc.perform(json(post(URL), validBody()).with(TestTokens.moderator()))
                .andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void create_businessThieuClaim_tra403() throws Exception {
        mvc.perform(json(post(URL), validBody()).with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void create_useCaseNemBadRequest_tra400Req003() throws Exception {
        when(useCase.create(any(), any())).thenThrow(new BadRequestException("campaign không hợp lệ"));
        mvc.perform(json(post(URL), validBody()).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.domainBadRequest())
                .andExpect(jsonPath("$.message").value("campaign không hợp lệ"));
    }

    @Test
    void create_useCaseNemConflict_tra409() throws Exception {
        when(useCase.create(any(), any())).thenThrow(new ConflictException("đã có tồn kho"));
        mvc.perform(json(post(URL), validBody()).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void create_contentTypeSai_tra415() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.TEXT_PLAIN).content(validBody()).with(TestTokens.business(BIZ)))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void create_sai_method_PATCH_tra405() throws Exception {
        mvc.perform(json(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(URL), validBody())
                        .with(TestTokens.business(BIZ)))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("REQ_004"));
    }

    // ---------- GET /inventories ----------

    @Test
    void list_hopLe_khongLoc_tra200() throws Exception {
        mvc.perform(get(URL).with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        verify(useCase).list(BIZ, null);
    }

    @Test
    void list_locCampaign_tra200() throws Exception {
        mvc.perform(get(URL).param("campaignId", CAMPAIGN.toString()).with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
        verify(useCase).list(BIZ, CAMPAIGN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void list_campaignIdSaiUuid_tra400(String campaignId) throws Exception {
        mvc.perform(get(URL).param("campaignId", campaignId).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void list_khongToken_tra401() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void list_koc_tra403() throws Exception {
        mvc.perform(get(URL).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    // ---------- PUT /inventories/{id} ----------

    @Test
    void update_hopLe_tra200() throws Exception {
        mvc.perform(json(put(URL + "/" + ID), "{\"totalQuantity\":5}").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(inventory.getId().toString()));
        verify(useCase).update(BIZ, ID, new ManageInventoryUseCase.UpdateCommand(5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"totalQuantity\":null}", "{\"totalQuantity\":-1}"})
    void update_totalQuantityThieuNullAm_tra400(String raw) throws Exception {
        mvc.perform(json(put(URL + "/" + ID), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.invalidField("totalQuantity"));
    }

    @Test
    void update_totalQuantity0_tra200() throws Exception {
        mvc.perform(json(put(URL + "/" + ID), "{\"totalQuantity\":0}").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"totalQuantity\":\"x\"}", "{\"totalQuantity\":2147483648}", "{", ""})
    void update_sainKieuHoacJsonHong_tra400(String raw) throws Exception {
        mvc.perform(json(put(URL + "/" + ID), raw).with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void update_pathIdSaiUuid_tra400(String id) throws Exception {
        mvc.perform(json(put(URL + "/" + id), "{\"totalQuantity\":1}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void update_khongTimThay_tra404() throws Exception {
        when(useCase.update(any(), any(), any())).thenThrow(new InventoryNotFoundException("không thấy"));
        mvc.perform(json(put(URL + "/" + ID), "{\"totalQuantity\":1}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void update_nhoHonDaGiu_tra400Req003() throws Exception {
        when(useCase.update(any(), any(), any())).thenThrow(new BadRequestException("nhỏ hơn số đã giữ"));
        mvc.perform(json(put(URL + "/" + ID), "{\"totalQuantity\":1}").with(TestTokens.business(BIZ)))
                .andExpectAll(RequestFixtures.domainBadRequest());
    }

    @Test
    void update_koc_tra403() throws Exception {
        mvc.perform(json(put(URL + "/" + ID), "{\"totalQuantity\":1}").with(TestTokens.koc()))
                .andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void update_khongToken_tra401() throws Exception {
        mvc.perform(json(put(URL + "/" + ID), "{\"totalQuantity\":1}")).andExpect(status().isUnauthorized());
    }

    // ---------- DELETE /inventories/{id} ----------

    @Test
    void delete_hopLe_tra204() throws Exception {
        mvc.perform(delete(URL + "/" + ID).with(TestTokens.business(BIZ))).andExpect(status().isNoContent());
        verify(useCase).delete(BIZ, ID);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123"})
    void delete_pathIdSaiUuid_tra400(String id) throws Exception {
        mvc.perform(delete(URL + "/" + id).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void delete_khongTimThay_tra404() throws Exception {
        doThrow(new InventoryNotFoundException("không thấy")).when(useCase).delete(any(), any());
        mvc.perform(delete(URL + "/" + ID).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.notFound());
    }

    @Test
    void delete_dangCoHangGiu_tra409() throws Exception {
        doThrow(new ConflictException("đang giữ hàng")).when(useCase).delete(any(), any());
        mvc.perform(delete(URL + "/" + ID).with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.conflict());
    }

    @Test
    void delete_koc_tra403() throws Exception {
        mvc.perform(delete(URL + "/" + ID).with(TestTokens.koc())).andExpectAll(RequestFixtures.forbidden());
    }

    @Test
    void delete_khongToken_tra401() throws Exception {
        mvc.perform(delete(URL + "/" + ID)).andExpect(status().isUnauthorized());
    }
}
