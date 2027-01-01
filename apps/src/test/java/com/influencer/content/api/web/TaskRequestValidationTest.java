package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.GetTaskViewQuery;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.model.ContentDraft;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.influencer.content.api.web.RequestFixtures.BIZ;
import static com.influencer.content.api.web.RequestFixtures.CAMPAIGN;
import static com.influencer.content.api.web.RequestFixtures.ID;
import static com.influencer.content.api.web.RequestFixtures.KOC;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dữ liệu request đầu vào — /api/v1/tasks/mine (phân trang) và /api/v1/tasks/{taskId}/drafts. */
@WebMvcTest(controllers = TaskController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class TaskRequestValidationTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");
    private static final UUID OTHER_BIZ = UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private GetTaskViewQuery query;
    @MockitoBean
    private KocResolvePort kocResolve;
    @MockitoBean
    private DraftRepositoryPort drafts;

    @BeforeEach
    void stub() {
        when(kocResolve.resolveKocId(any())).thenReturn(KOC);
        when(query.listForKoc(any(), any(), anyInt(), anyInt())).thenAnswer(inv ->
                new GetTaskViewQuery.TaskPage(List.of(), inv.getArgument(2), inv.getArgument(3), 0));
    }

    // ---------- GET /tasks/mine ----------

    @Test
    void mine_macDinhPage0Size20() throws Exception {
        mvc.perform(get("/api/v1/tasks/mine").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(20));
        verify(query).listForKoc(KOC, null, 0, 20);
    }

    @ParameterizedTest
    @CsvSource({"0,1", "3,50", "0,100"})
    void mine_phanTrangHopLe(int page, int size) throws Exception {
        mvc.perform(get("/api/v1/tasks/mine").param("page", "" + page).param("size", "" + size)
                .param("campaignId", CAMPAIGN.toString()).with(TestTokens.koc())).andExpect(status().isOk());
        verify(query).listForKoc(KOC, CAMPAIGN, page, size);
    }

    @ParameterizedTest
    @CsvSource({"page,abc", "size,x", "page,1.5", "size,2147483648", "campaignId,abc"})
    void mine_saiKieu_tra400(String name, String value) throws Exception {
        mvc.perform(get("/api/v1/tasks/mine").param(name, value).with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
        verify(query, never()).listForKoc(any(), any(), anyInt(), anyInt());
    }

    @Disabled("BUG: page/size âm hoặc size=0 không validate ở controller — TaskViewService.subList(page*size) "
            + "ném IndexOutOfBounds → 500 (page=-1) hoặc trả trang rỗng vô nghĩa (size=0); mong đợi 400")
    @ParameterizedTest
    @CsvSource({"-1,20", "0,-1", "0,0", "-5,-5"})
    void mine_pageSizeAmHoac0_tra400(int page, int size) throws Exception {
        mvc.perform(get("/api/v1/tasks/mine").param("page", "" + page).param("size", "" + size).with(TestTokens.koc()))
                .andExpect(status().isBadRequest());
    }

    @Disabled("BUG: size không có trần — size=1000000 vẫn chuyển xuống query; page*size có thể tràn int; mong đợi 400 (hoặc clamp)")
    @ParameterizedTest
    @CsvSource({"0,1000000", "2147483647,2"})
    void mine_sizeQuaLonHoacTran_tra400(int page, int size) throws Exception {
        mvc.perform(get("/api/v1/tasks/mine").param("page", "" + page).param("size", "" + size).with(TestTokens.koc()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mine_quyen() throws Exception {
        mvc.perform(get("/api/v1/tasks/mine").with(TestTokens.business(BIZ))).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get("/api/v1/tasks/mine").with(TestTokens.moderator())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get("/api/v1/tasks/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/tasks/mine").with(TestTokens.admin())).andExpect(status().isOk());
    }

    // ---------- GET /tasks/{taskId}/drafts ----------

    @Test
    void drafts_koc_chiThayDraftCuaMinh_sapXepMoiNhatTruoc() throws Exception {
        ContentDraft mineOld = ContentDraft.create(CAMPAIGN, ID, BIZ, KOC, 1, "https://cdn/1.mp4", NOW);
        ContentDraft mineNew = ContentDraft.create(CAMPAIGN, ID, BIZ, KOC, 2, "https://cdn/2.mp4", NOW.plusSeconds(60));
        ContentDraft other = ContentDraft.create(CAMPAIGN, ID, BIZ, UUID.randomUUID(), 1, "https://cdn/3.mp4", NOW);
        when(drafts.findByTaskId(ID)).thenReturn(List.of(mineOld, other, mineNew));
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts").with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(mineNew.getId().toString()));
    }

    @Test
    void drafts_business_locTheoTenant() throws Exception {
        ContentDraft own = ContentDraft.create(CAMPAIGN, ID, BIZ, KOC, 1, "https://cdn/1.mp4", NOW);
        ContentDraft foreign = ContentDraft.create(CAMPAIGN, ID, OTHER_BIZ, KOC, 1, "https://cdn/2.mp4", NOW);
        when(drafts.findByTaskId(ID)).thenReturn(List.of(own, foreign));
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts").with(TestTokens.business(BIZ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts").with(TestTokens.admin()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void drafts_taskKhongCoDraft_tra200Rong() throws Exception {
        when(drafts.findByTaskId(any())).thenReturn(List.of());
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts").with(TestTokens.koc()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "123", "00000000-0000-0000-0000"})
    void drafts_taskIdSai_tra400(String id) throws Exception {
        mvc.perform(get("/api/v1/tasks/" + id + "/drafts").with(TestTokens.koc())).andExpectAll(RequestFixtures.malformed());
    }

    @Test
    void drafts_quyen() throws Exception {
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts").with(TestTokens.moderator())).andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts").with(TestTokens.businessWithoutTenantClaim()))
                .andExpectAll(RequestFixtures.forbidden());
        mvc.perform(get("/api/v1/tasks/" + ID + "/drafts")).andExpect(status().isUnauthorized());
    }
}
