package com.influencer.content.infra.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.AiContentCheckPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.DraftAiReview;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** JSON đúng như koc-scoring /api/v1/content/check trả về (snake_case, ContentCheckResult). */
class AiContentCheckAdapterTest {

    private HttpServer server;
    private AiContentCheckAdapter adapter;
    private final AtomicReference<String> posted = new AtomicReference<>();
    private final AtomicReference<String> apiKey = new AtomicReference<>();
    private volatile int getStatus = 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/content/check", ex -> {
            apiKey.set(ex.getRequestHeaders().getFirst("X-Api-Key"));
            if ("POST".equals(ex.getRequestMethod())) {
                posted.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                reply(ex, 202, "{\"job_id\":\"7d16ba85-6c53-4dfc-bafe-56ed3997904c\",\"status\":\"queued\","
                        + "\"rule_precheck\":[]}");
                return;
            }
            reply(ex, getStatus, getStatus != 200 ? "{\"detail\":\"not found\"}" : """
                    {"job_id":"7d16ba85-6c53-4dfc-bafe-56ed3997904c","submission_id":"draft-x-1","status":"done",
                     "verdict":"needs_review","engine":"gemini","summary":"KOC swatch son","error":null,
                     "engine_detail":{"model":"gemini-3.5-flash-lite"},"timings_ms":{"download":10},
                     "criteria":[
                       {"id":"T1","type":"visual","required":true,"result":"pass","detail":"gemini (visual)",
                        "evidence":[{"source":"visual","text":"KOC thoa son lên môi","start":null,"end":null,
                                     "frame_time":null,"timestamp":"00:14","approx":true}],
                        "coverage":null,"order_ok":null,"points":null},
                       {"id":"G1","type":"visual","required":true,"result":"uncertain","detail":null,"evidence":[]}],
                     "extra":{"media_kind":"video"}}
                    """);
        });
        server.start();
        adapter = new AiContentCheckAdapter(RestClient.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .defaultHeader(AiScoringClientAdapter.API_KEY_HEADER, "k".repeat(40)).build());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void reply(HttpExchange ex, int status, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    @Test
    void submitSendsVisualChecklistInKocScoringFormat() throws Exception {
        UUID draft = UUID.randomUUID();
        var submitted = adapter.submit("draft-" + draft + "-1", draft, UUID.randomUUID(), UUID.randomUUID(), "tiktok",
                "https://res.cloudinary.com/x/video/authenticated/s--sig--/v.mp4", "x".repeat(400), List.of(
                        new DraftAiReview.Criterion("T1", "task", "Có cảnh thoa son lên môi"),
                        new DraftAiReview.Criterion("G1", "guideline", "Ánh sáng tự nhiên")));
        assertThat(submitted.jobId()).isEqualTo("7d16ba85-6c53-4dfc-bafe-56ed3997904c");
        assertThat(submitted.status()).isEqualTo("queued");
        assertThat(apiKey.get()).hasSize(40);

        JsonNode body = new ObjectMapper().readTree(posted.get());
        assertThat(body.get("submission_id").asText()).isEqualTo("draft-" + draft + "-1");
        assertThat(body.at("/post/post_id").asText()).isEqualTo(draft.toString());
        assertThat(body.at("/post/platform").asText()).isEqualTo("tiktok");
        assertThat(body.get("video_url").asText()).startsWith("https://res.cloudinary.com/");
        assertThat(body.at("/checklist/version").asInt()).isEqualTo(1);
        assertThat(body.at("/checklist/brand_context").asText()).hasSize(AiContentCheckAdapter.MAX_BRAND_CONTEXT);
        JsonNode c = body.at("/checklist/criteria/0");
        assertThat(c.get("type").asText()).isEqualTo("visual");
        assertThat(c.get("text").asText()).isEqualTo("Có cảnh thoa son lên môi");
        assertThat(c.has("group")).isFalse();                       // group chỉ dùng phía content-service
    }

    @Test
    void getParsesResultAndMaps404ToNotFound() {
        AiContentCheckPort.JobResult r = adapter.get("7d16ba85-6c53-4dfc-bafe-56ed3997904c");
        assertThat(r.status()).isEqualTo("done");
        assertThat(r.verdict()).isEqualTo("needs_review");
        assertThat(r.engine()).isEqualTo("gemini");
        assertThat(r.outcomes()).hasSize(2);
        assertThat(r.outcomes().get(0).evidence().get(0).timestamp()).isEqualTo("00:14");
        assertThat(r.notFound()).isFalse();

        getStatus = 404;
        assertThat(adapter.get("x").notFound()).isTrue();
        getStatus = 503;
        assertThatThrownBy(() -> adapter.get("x")).isInstanceOf(VerificationTemporarilyUnavailableException.class)
                .hasMessageContaining("HTTP 503");
    }
}
