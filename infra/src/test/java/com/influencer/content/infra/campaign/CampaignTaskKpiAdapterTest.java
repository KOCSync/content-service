package com.influencer.content.infra.campaign;

import com.influencer.content.core.application.port.out.CampaignTaskKpiPort.Outcome;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignTaskKpiAdapterTest {

    private HttpServer server;
    private final AtomicInteger status = new AtomicInteger(204);
    private final AtomicReference<String> method = new AtomicReference<>();
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> secret = new AtomicReference<>();
    private final AtomicReference<String> contentType = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/campaign/api/v1/internal/tasks/", exchange -> {
            try (exchange) {
                method.set(exchange.getRequestMethod());
                path.set(exchange.getRequestURI().getPath());
                secret.set(exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
                contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
                body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(status.get(), -1);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private CampaignTaskKpiAdapter adapter(String secretValue) {
        return new CampaignTaskKpiAdapter("http://127.0.0.1:" + server.getAddress().getPort() + "/campaign",
                secretValue);
    }

    @Test
    void sendsPutWithSecretAndBodyAndMaps204ToRecorded() {
        UUID taskId = UUID.randomUUID();
        var adapter = adapter("fixture-secret");

        assertThat(adapter.isConfigured()).isTrue();
        assertThat(adapter.reportKpiResult(taskId, 12_000, 800, Instant.parse("2027-01-08T02:30:00Z")))
                .isEqualTo(Outcome.RECORDED);

        assertThat(method.get()).isEqualTo("PUT");
        assertThat(path.get()).isEqualTo("/campaign/api/v1/internal/tasks/" + taskId + "/kpi-result");
        assertThat(secret.get()).isEqualTo("fixture-secret");
        assertThat(contentType.get()).startsWith("application/json");
        assertThat(body.get()).contains("\"views\":12000", "\"likes\":800",
                "\"measuredAt\":\"2027-01-08T02:30:00Z\"");
    }

    @Test
    void maps409ToScoresFinalized() {
        status.set(409);
        assertThat(adapter("fixture-secret").reportKpiResult(UUID.randomUUID(), 1, 1, Instant.EPOCH))
                .isEqualTo(Outcome.SCORES_FINALIZED);
    }

    @Test
    void otherStatusesThrowSoJobRetries() {
        var adapter = adapter("fixture-secret");
        for (int code : new int[]{404, 401, 400, 500, 503}) {
            status.set(code);
            assertThatThrownBy(() -> adapter.reportKpiResult(UUID.randomUUID(), 1, 1, Instant.EPOCH))
                    .as("HTTP %d", code)
                    .isInstanceOf(RestClientException.class);
        }
    }

    @Test
    void networkErrorThrows() {
        var adapter = new CampaignTaskKpiAdapter("http://127.0.0.1:1/campaign", "fixture-secret");
        assertThatThrownBy(() -> adapter.reportKpiResult(UUID.randomUUID(), 1, 1, Instant.EPOCH))
                .isInstanceOf(RestClientException.class);
    }

    @Test
    void blankSecretIsNotConfiguredAndNeverCalls() {
        for (String blank : new String[]{null, "", "   "}) {
            var adapter = adapter(blank);
            assertThat(adapter.isConfigured()).isFalse();
            assertThatThrownBy(() -> adapter.reportKpiResult(UUID.randomUUID(), 1, 1, Instant.EPOCH))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThat(method.get()).isNull();
    }
}
