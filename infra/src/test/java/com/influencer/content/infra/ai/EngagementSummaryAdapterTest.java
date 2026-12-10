package com.influencer.content.infra.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.domain.service.EngagementSignalRules.Signal;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;

class EngagementSummaryAdapterTest {
    @Test
    void sendsComputedSignalsAndMissingCodesAndReturnsOnlyText() throws Exception {
        var request = new AtomicReference<JsonNode>();
        var mapper = new ObjectMapper();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/engagement/summary", exchange -> {
            try (exchange) {
                request.set(mapper.readTree(exchange.getRequestBody()));
                byte[] response = "{\"summary\":\"R1 observed; R5 lacks data\",\"score\":99}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        try {
            var client = RestClient.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var adapter = new PostEngagementAuditAdapter(client);
            var signal = new Signal("R1", "TRIGGERED", 0.02, 0.1, 5, 0.05, null, null);
            assertThat(adapter.summarize(List.of(signal), List.of("R5"))).isEqualTo("R1 observed; R5 lacks data");
            var payload = request.get();
            assertThat(payload.properties()).extracting(java.util.Map.Entry::getKey)
                    .containsExactlyInAnyOrder("signals", "insufficient_rules", "instruction");
            assertThat(payload.path("signals").get(0).path("code").asText()).isEqualTo("R1");
            assertThat(payload.path("insufficient_rules").get(0).asText()).isEqualTo("R5");
        } finally {
            server.stop(0);
        }
    }
}
