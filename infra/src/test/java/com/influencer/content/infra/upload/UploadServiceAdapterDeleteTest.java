package com.influencer.content.infra.upload;

import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** deleteDraftFile → DELETE /api/v1/internal/files/{id} của upload-service (job lưu trữ video). */
class UploadServiceAdapterDeleteTest {

    private HttpServer server;
    private final Map<String, Integer> statuses = new ConcurrentHashMap<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final Map<String, String> bodies = new ConcurrentHashMap<>();

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/upload/api/v1/internal/files/", exchange -> {
            try (exchange) {
                String id = exchange.getRequestURI().getPath().substring("/upload/api/v1/internal/files/".length());
                calls.add(exchange.getRequestMethod() + " " + id + " secret="
                        + exchange.getRequestHeaders().getFirst("X-Internal-Secret")
                        + " caller=" + exchange.getRequestHeaders().getFirst("X-Caller"));
                int status = statuses.getOrDefault(id, 204);
                String body = bodies.get(id);
                if (body == null) {
                    exchange.sendResponseHeaders(status, -1);
                } else {
                    byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private UploadServiceAdapter adapter() {
        return new UploadServiceAdapter("http://127.0.0.1:" + server.getAddress().getPort() + "/upload",
                "fixture-secret", id -> id);
    }

    @Test
    void goiDeleteVoiSecretVaCaller() {
        UUID id = UUID.randomUUID();
        adapter().deleteDraftFile(id);
        assertThat(calls).containsExactly("DELETE " + id + " secret=fixture-secret caller=content-service");
    }

    @Test
    void khongCoTep404_UPL_001_coiNhuXong() {
        UUID id = UUID.randomUUID();
        statuses.put(id.toString(), 404);
        bodies.put(id.toString(), "{\"code\":\"UPL_001\",\"status\":404,\"message\":\"Not Found\"}");
        assertThatCode(() -> adapter().deleteDraftFile(id)).doesNotThrowAnyException();
    }

    @Test
    void notFoundKhongPhaiUPL_001_laTamThoi() {
        // upload-service thiếu secret nội bộ / sai base-url cũng trả 404 — không được coi là đã xoá
        UUID noSecret = UUID.randomUUID();
        statuses.put(noSecret.toString(), 404);
        bodies.put(noSecret.toString(), "{\"code\":\"NOT_FOUND\",\"status\":404}");
        UUID empty = UUID.randomUUID();
        statuses.put(empty.toString(), 404);
        for (UUID id : new UUID[]{noSecret, empty}) {
            assertThatThrownBy(() -> adapter().deleteDraftFile(id))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        }
    }

    @Test
    void loiKhac_laTamThoi() {
        for (int status : new int[]{403, 409, 500, 503}) {
            UUID id = UUID.randomUUID();
            statuses.put(id.toString(), status);
            assertThatThrownBy(() -> adapter().deleteDraftFile(id))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class)
                    .hasMessageContaining(String.valueOf(status));
        }
        var dead = new UploadServiceAdapter("http://127.0.0.1:1/upload", "s", id -> id);
        assertThatThrownBy(() -> dead.deleteDraftFile(UUID.randomUUID()))
                .isInstanceOf(VerificationTemporarilyUnavailableException.class);
    }
}
