package com.influencer.content.infra.campaign;

import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CampaignOwnerAdapterTest {
    @Test
    void resolvesOwnerWithCallerTokenAndRejectsUnverifiedResponses() throws Exception {
        UUID campaignId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID deniedId = UUID.randomUUID();
        UUID failedId = UUID.randomUUID();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/campaign/api/v1/campaigns/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                if (!"Bearer caller-fixture".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                        || path.endsWith(deniedId.toString())) {
                    exchange.sendResponseHeaders(403, -1);
                } else if (path.endsWith(failedId.toString())) {
                    exchange.sendResponseHeaders(500, -1);
                } else {
                    byte[] body = """
                            {"id":"%s","businessId":"%s","name":"Fixture"}
                            """.formatted(campaignId, ownerId).getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            }
        });
        server.start();
        try {
            var jwt = Jwt.withTokenValue("caller-fixture").header("alg", "RS256").subject("koc").build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
            var adapter = new CampaignOwnerAdapter("http://127.0.0.1:" + server.getAddress().getPort() + "/campaign");
            assertThat(adapter.requireBusinessId(campaignId)).isEqualTo(ownerId);
            assertThatThrownBy(() -> adapter.requireBusinessId(deniedId))
                    .isInstanceOf(OperationNotPermittedException.class);
            assertThatThrownBy(() -> adapter.requireBusinessId(failedId))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
            assertThatThrownBy(() -> adapter.requireBusinessId(UUID.randomUUID()))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
        } finally {
            SecurityContextHolder.clearContext();
            server.stop(0);
        }
    }

    @Test
    void readsCampaignStatusAndFailsClosedWhenCampaignServiceIsUnavailable() throws Exception {
        UUID cancelledId = UUID.randomUUID();
        UUID missingStatusId = UUID.randomUUID();
        UUID failedId = UUID.randomUUID();
        UUID slowId = UUID.randomUUID();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/campaign/api/v1/campaigns/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getPath();
                String id = path.substring(path.lastIndexOf('/') + 1);
                if (id.equals(failedId.toString())) {
                    exchange.sendResponseHeaders(503, -1);
                    return;
                }
                if (id.equals(slowId.toString())) {
                    try {
                        Thread.sleep(4_000);   // vượt read timeout 3s
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                String status = id.equals(missingStatusId.toString()) ? "" : ",\"status\":\"CANCELLED\"";
                byte[] body = """
                        {"id":"%s","businessId":"%s"%s}
                        """.formatted(id, UUID.randomUUID(), status).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (java.io.IOException ignored) {
                // client đã ngắt vì timeout
            }
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        try {
            var jwt = Jwt.withTokenValue("caller-fixture").header("alg", "RS256").subject("koc").build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
            var adapter = new CampaignOwnerAdapter("http://127.0.0.1:" + server.getAddress().getPort() + "/campaign");
            assertThat(adapter.requireStatus(cancelledId)).isEqualTo("CANCELLED");
            assertThatThrownBy(() -> adapter.requireStatus(missingStatusId))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
            assertThatThrownBy(() -> adapter.requireStatus(failedId))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class)
                    .hasMessageContaining("trạng thái chiến dịch");
            assertThatThrownBy(() -> adapter.requireStatus(slowId))
                    .isInstanceOf(VerificationTemporarilyUnavailableException.class);
            SecurityContextHolder.clearContext();
            assertThatThrownBy(() -> adapter.requireStatus(cancelledId))
                    .isInstanceOf(OperationNotPermittedException.class);
        } finally {
            SecurityContextHolder.clearContext();
            server.stop(0);
        }
    }
}
