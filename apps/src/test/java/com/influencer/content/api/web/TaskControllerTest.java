package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.GetTaskViewQuery;
import com.influencer.content.core.application.port.in.GetTaskViewQuery.TaskPage;
import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.model.TaskStatus;
import com.influencer.content.core.domain.model.TaskView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * F15 — Task view computed (Phase 1: KOC GET /mine).
 */
@WebMvcTest(controllers = TaskController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class TaskControllerTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID KOC_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID CAMPAIGN_ID = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeTaskViewQuery fakeQuery;

    @Test
    void kocXemMine_traVeTaskList() throws Exception {
        fakeQuery.returnPage = new TaskPage(List.of(
                new TaskView(CAMPAIGN_ID, CAMPAIGN_ID, KOC_ID, null,
                        Instant.parse("2026-06-10T00:00:00Z"),
                        TaskStatus.PENDING, 3, 0, null, null)
        ), 0, 20, 1);

        mockMvc.perform(get("/api/v1/tasks/mine")
                        .with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.tasks[0].campaignId").value(CAMPAIGN_ID.toString()))
                .andExpect(jsonPath("$.tasks[0].status").value("PENDING"));
    }

    @Test
    void locTheoCampaign_traVeSubset() throws Exception {
        fakeQuery.returnPage = new TaskPage(List.of(
                new TaskView(UUID.randomUUID(), CAMPAIGN_ID, KOC_ID, null,
                        Instant.parse("2026-06-10T00:00:00Z"),
                        TaskStatus.SUBMITTED, 3, 0, "SUBMITTED", null)
        ), 0, 20, 1);

        mockMvc.perform(get("/api/v1/tasks/mine")
                        .param("campaignId", CAMPAIGN_ID.toString())
                        .with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks[0].status").value("SUBMITTED"));
    }

    @Test
    void phanTrang_macDinh0_20() throws Exception {
        fakeQuery.returnPage = new TaskPage(List.of(), 0, 20, 0);

        mockMvc.perform(get("/api/v1/tasks/mine")
                        .with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tasks").isEmpty())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        FakeTaskViewQuery taskViewQuery() {
            return new FakeTaskViewQuery();
        }

        @Bean
        KocResolvePort kocResolvePort() {
            return userId -> KOC_ID;
        }

        @Bean
        DraftRepositoryPort draftRepositoryPort() {
            return new DraftRepositoryPort() {
                @Override public boolean hasUnownedDrafts(UUID campaignId) { return false; }
                @Override public void assignUnownedDrafts(UUID campaignId, UUID businessId) {
                    throw new UnsupportedOperationException();
                }
                @Override
                public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findByTaskId(UUID taskId) {
                    return java.util.List.of();
                }
                @Override public com.influencer.content.core.domain.model.ContentDraft save(com.influencer.content.core.domain.model.ContentDraft d) { return d; }
                @Override public java.util.Optional<com.influencer.content.core.domain.model.ContentDraft> findById(UUID id) { return java.util.Optional.empty(); }
                @Override public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findByCampaignIdAndKocId(UUID c, UUID k) { return java.util.List.of(); }
                @Override public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findByCampaignId(UUID c) { return java.util.List.of(); }
                @Override public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findByBusinessId(UUID b) { return java.util.List.of(); }
                @Override public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findByBusinessIdAndCampaignId(UUID b, UUID c) { return java.util.List.of(); }
                @Override public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findByKocId(UUID k) { return java.util.List.of(); }
                @Override public java.util.List<com.influencer.content.core.domain.model.ContentDraft> findAll() { return java.util.List.of(); }
                @Override public int findMaxVersion(UUID c, UUID k) { return 0; }
                @Override public boolean existsSubmitted(UUID c, UUID k) { return false; }
            };
        }
    }

    static class FakeTaskViewQuery implements GetTaskViewQuery {
        TaskPage returnPage = new TaskPage(List.of(), 0, 20, 0);

        @Override
        public TaskPage listForKoc(UUID kocId, UUID campaignId, int page, int size) {
            return returnPage;
        }
    }
}
