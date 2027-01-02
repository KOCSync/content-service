package com.influencer.content.infra.campaign;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignInternalStatusAdapterTest {

    private static final String SECRET = "fixture-internal-secret";
    private HttpServer server;
    private final Map<UUID, Object[]> responses = new ConcurrentHashMap<>();   // id -> {http status, body}

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/campaign/api/v1/internal/campaigns/", exchange -> {
            try (exchange) {
                String[] parts = exchange.getRequestURI().getPath().split("/");
                UUID id = UUID.fromString(parts[parts.length - 2]);
                if (!SECRET.equals(exchange.getRequestHeaders().getFirst("X-Internal-Secret"))
                        || exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                Object[] r = responses.getOrDefault(id, new Object[]{404, null});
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

    private CampaignInternalStatusAdapter adapter(String secret) {
        return new CampaignInternalStatusAdapter("http://127.0.0.1:" + server.getAddress().getPort() + "/campaign",
                secret);
    }

    @Test
    void tra_status_bang_internal_secret_khong_gui_jwt() {
        UUID id = UUID.randomUUID();
        responses.put(id, new Object[]{200, "{\"id\":\"%s\",\"status\":\"CANCELLED\"}".formatted(id)});
        assertThat(adapter(SECRET).requireStatus(id)).isEqualTo("CANCELLED");
    }

    @Test
    void loi_404_cung_la_tam_thoi_khong_huy_job() {
        // 404 có thể do campaign-service chưa có route (deploy lệch) hoặc sai base-url
        assertThatThrownBy(() -> adapter(SECRET).requireStatus(UUID.randomUUID()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void loi_5xx_403_sai_id_thieu_status_la_tam_thoi() {
        UUID failed = UUID.randomUUID();
        responses.put(failed, new Object[]{500, null});
        UUID wrongId = UUID.randomUUID();
        responses.put(wrongId, new Object[]{200, "{\"id\":\"%s\",\"status\":\"ACTIVE\"}".formatted(UUID.randomUUID())});
        UUID blank = UUID.randomUUID();
        responses.put(blank, new Object[]{200, "{\"id\":\"%s\",\"status\":\" \"}".formatted(blank)});
        var ok = adapter(SECRET);
        for (UUID id : new UUID[]{failed, wrongId, blank}) {
            assertThatThrownBy(() -> ok.requireStatus(id)).isInstanceOf(VerificationTemporarilyUnavailableException.class);
        }
        UUID active = UUID.randomUUID();
        responses.put(active, new Object[]{200, "{\"id\":\"%s\",\"status\":\"ACTIVE\"}".formatted(active)});
        assertThatThrownBy(() -> adapter("wrong-secret").requireStatus(active))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void chua_cau_hinh_secret_khong_goi_mang_va_la_tam_thoi() {
        assertThatThrownBy(() -> adapter(" ").requireStatus(UUID.randomUUID()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        assertThatThrownBy(() -> adapter(null).requireStatus(UUID.randomUUID()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void campaign_service_khong_chay_la_tam_thoi() {
        var dead = new CampaignInternalStatusAdapter("http://127.0.0.1:1/campaign", SECRET);
        assertThatThrownBy(() -> dead.requireStatus(UUID.randomUUID()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void findStatus_campaignKhongTonTai_empty_requireStatusVan503() {
        UUID id = UUID.randomUUID();
        responses.put(id, new Object[]{404,
                "{\"status\":404,\"detail\":\"Campaign not found: " + id + "\"}"});

        assertThat(adapter(SECRET).findStatus(id)).isEmpty();
        // Job YouTube giữ nguyên: 404 là lỗi tạm thời.
        assertThatThrownBy(() -> adapter(SECRET).requireStatus(id))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void findStatus_404KhongPhaiCampaignNotFound_van503() {
        UUID id = UUID.randomUUID(); // không đặt response → 404 không body (sai route / base-url)
        assertThatThrownBy(() -> adapter(SECRET).findStatus(id))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        UUID other = UUID.randomUUID();
        responses.put(other, new Object[]{404, "{\"status\":404,\"error\":\"Not Found\"}"});
        assertThatThrownBy(() -> adapter(SECRET).findStatus(other))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }

    @Test
    void findStatus_coCampaign_traStatus() {
        UUID id = UUID.randomUUID();
        responses.put(id, new Object[]{200, "{\"id\":\"" + id + "\",\"status\":\"CANCELLED\"}"});
        assertThat(adapter(SECRET).findStatus(id)).contains("CANCELLED");
    }
}
