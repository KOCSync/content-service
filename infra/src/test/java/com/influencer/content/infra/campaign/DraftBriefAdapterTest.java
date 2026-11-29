package com.influencer.content.infra.campaign;

import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** JSON đúng như campaign-service CampaignResponse / PageResponse<TaskWithCampaignResponse>. */
class DraftBriefAdapterTest {

    private static final UUID CAMPAIGN = UUID.fromString("0d7a411c-3ee1-45b2-bd1a-e61e3498768a");
    private static final UUID TASK = UUID.fromString("3a7842d2-b349-4ad6-9aa2-75e28e1cde6b");

    private HttpServer server;
    private DraftBriefAdapter adapter;
    private final List<String> auth = new CopyOnWriteArrayList<>();
    private final List<String> taskQueries = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/campaigns/" + CAMPAIGN, ex -> {
            auth.add(ex.getRequestHeaders().getFirst("Authorization"));
            reply(ex, 200, """
                    {"id":"%s","code":"CMP001","businessId":"%s","name":"Trắng Da","status":"ACTIVE",
                     "requirement":{"mandatoryHashtags":"#trangda","publicationSchedule":null,
                                    "brandGuidelines":"Swatch đủ 6 màu\\nÁnh sáng tự nhiên"},
                     "contentFormats":["VIDEO"],"targetPlatforms":["TIKTOK","FACEBOOK"],"kpis":[],"milestones":[],
                     "acceptedKocQty":2}
                    """.formatted(CAMPAIGN, UUID.randomUUID()));
        });
        server.createContext("/api/v1/tasks/mine", ex -> {
            taskQueries.add(ex.getRequestURI().getQuery());
            boolean first = ex.getRequestURI().getQuery().contains("page=0");
            String other = "{\"id\":\"%s\",\"title\":\"khác\",\"description\":\"x\",\"campaignId\":\"%s\"}"
                    .formatted(UUID.randomUUID(), CAMPAIGN);
            String mine = "{\"id\":\"%s\",\"workspaceId\":\"%s\",\"title\":\"Quảng cáo BHA\","
                    + "\"description\":\"Quay video review 60s\",\"status\":\"IN_PROGRESS\",\"campaignId\":\"%s\","
                    + "\"campaignName\":\"Trắng Da\",\"kocId\":\"%s\"}";
            String items = first
                    ? String.join(",", java.util.Collections.nCopies(DraftBriefAdapter.PAGE_SIZE, other))
                    : mine.formatted(TASK, UUID.randomUUID(), CAMPAIGN, UUID.randomUUID());
            reply(ex, 200, "{\"items\":[" + items + "],\"page\":0,\"size\":50,\"totalElements\":51}");
        });
        server.start();
        adapter = new DraftBriefAdapter("http://127.0.0.1:" + server.getAddress().getPort());
        Jwt jwt = Jwt.withTokenValue("koc-jwt").header("alg", "none").subject(UUID.randomUUID().toString())
                .claim("role", "koc").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void stop() {
        server.stop(0);
        SecurityContextHolder.clearContext();
    }

    private static void reply(HttpExchange ex, int status, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    @Test
    void forwardsKocJwtAndFindsTaskAcrossPages() {
        var brief = adapter.brief(CAMPAIGN, TASK);
        assertThat(brief.campaignName()).isEqualTo("Trắng Da");
        assertThat(brief.brandGuidelines()).isEqualTo("Swatch đủ 6 màu\nÁnh sáng tự nhiên");
        assertThat(brief.platform()).isEqualTo("tiktok");
        assertThat(brief.taskTitle()).isEqualTo("Quảng cáo BHA");
        assertThat(brief.taskDescription()).isEqualTo("Quay video review 60s");
        assertThat(auth).containsOnly("Bearer koc-jwt");
        assertThat(taskQueries).hasSize(2);

        assertThat(adapter.brief(CAMPAIGN, null).taskDescription()).isNull();   // bản nháp không gắn task
    }

    @Test
    void unknownTaskOrNoLoginRefused() {
        assertThatThrownBy(() -> adapter.brief(CAMPAIGN, UUID.randomUUID()))
                .isInstanceOf(OperationNotPermittedException.class);
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> adapter.brief(CAMPAIGN, TASK)).isInstanceOf(OperationNotPermittedException.class);
    }
}
