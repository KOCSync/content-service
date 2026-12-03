package com.influencer.content;

import com.influencer.content.infra.koc.YouTubeVideoQueryAdapter;
import com.influencer.content.core.domain.exception.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class YouTubeVideoGatewayHttpTest {
    @Test void expiredAuthorizationAndMissingScopesAreNotReportedAsServiceOutages() throws Exception {
        for (String code : new String[]{"REAUTH_REQUIRED", "PERMISSION_REQUIRED"}) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/v1/internal/social/youtube/videos/", exchange -> {
                byte[] body = "{\"message\":\"sensitive-upstream-marker\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("X-Social-Error", code);
                exchange.sendResponseHeaders(422, body.length);
                try (var stream = exchange.getResponseBody()) { stream.write(body); }
            });
            server.start();
            try {
                var adapter = new YouTubeVideoQueryAdapter("http://127.0.0.1:" + server.getAddress().getPort(), "fixture-secret");
                assertThatThrownBy(() -> adapter.fetchVideoInfo(UUID.randomUUID(), "abcdefghijk"))
                        .isInstanceOf(SocialAccountActionRequiredException.class)
                        .hasMessageContaining("YouTube").hasMessageNotContaining("sensitive-upstream-marker");
            } finally { server.stop(0); }
        }
    }
}
