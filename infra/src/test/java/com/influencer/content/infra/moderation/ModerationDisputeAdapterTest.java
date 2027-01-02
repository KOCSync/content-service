package com.influencer.content.infra.moderation;

import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModerationDisputeAdapterTest {

    private static final String SECRET = "fixture-internal-secret";
    private HttpServer server;
    private final Map<UUID, Object[]> responses = new ConcurrentHashMap<>();   // campaignId -> {status, body}
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/moderation/api/v1/internal/disputes/active", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                if (!SECRET.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                String query = exchange.getRequestURI().getQuery();
                UUID id = UUID.fromString(query.substring(query.indexOf('=') + 1));
                Object[] r = responses.getOrDefault(id, new Object[]{500, null});
                if (r[1] == null) {
                    exchange.sendResponseHeaders((int) r[0], -1);
                    return;
                }
                byte[] body = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders((int) r[0], body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ModerationDisputeAdapter adapter(String baseUrl, String secret) {
        return new ModerationDisputeAdapter(baseUrl, secret);
    }

    private String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/moderation";
    }

    @Test
    void traActiveTheoModeration() {
        UUID open = UUID.randomUUID();
        UUID closed = UUID.randomUUID();
        responses.put(open, new Object[]{200, "{\"campaignId\":\"%s\",\"active\":true}".formatted(open)});
        responses.put(closed, new Object[]{200, "{\"campaignId\":\"%s\",\"active\":false}".formatted(closed)});
        assertThat(adapter(url(), SECRET).hasActiveDispute(open)).isTrue();
        assertThat(adapter(url(), SECRET).hasActiveDispute(closed)).isFalse();
    }

    @Test
    void loi5xx_403_saiCampaign_thieuActive_laTamThoi() {
        UUID failed = UUID.randomUUID();
        UUID wrongId = UUID.randomUUID();
        responses.put(wrongId, new Object[]{200, "{\"campaignId\":\"%s\",\"active\":false}".formatted(UUID.randomUUID())});
        UUID missing = UUID.randomUUID();
        responses.put(missing, new Object[]{200, "{\"campaignId\":\"%s\"}".formatted(missing)});
        for (UUID id : new UUID[]{failed, wrongId, missing}) {
            assertThatThrownBy(() -> adapter(url(), SECRET).hasActiveDispute(id))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        }
        UUID ok = UUID.randomUUID();
        responses.put(ok, new Object[]{200, "{\"campaignId\":\"%s\",\"active\":false}".formatted(ok)});
        assertThatThrownBy(() -> adapter(url(), "wrong").hasActiveDispute(ok))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void chuaCauHinhUrlHoacSecret_khongGoiMang_laTamThoi() {
        for (String[] cfg : new String[][]{{"", SECRET}, {null, SECRET}, {url(), " "}, {url(), null}}) {
            assertThatThrownBy(() -> adapter(cfg[0], cfg[1]).hasActiveDispute(UUID.randomUUID()))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        }
        assertThat(calls.get()).isZero();
    }

    @Test
    void moderationKhongChay_laTamThoi() {
        assertThatThrownBy(() -> adapter("http://127.0.0.1:1/moderation", SECRET).hasActiveDispute(UUID.randomUUID()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }
}
