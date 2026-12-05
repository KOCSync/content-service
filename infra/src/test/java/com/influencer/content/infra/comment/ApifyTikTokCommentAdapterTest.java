package com.influencer.content.infra.comment;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ApifyTikTokCommentAdapterTest {

    @Test
    void mapsApidojoUserAndTimestampAndDropsDuplicateIds() throws Exception {
        String row = """
                {"id":"123","text":"Sản phẩm tốt 👍","user":{"username":"public-handle",
                "avatarUrl":"https://example.com/signed-avatar"},"createdAt":"2026-06-02T21:14:24Z",
                "likeCount":3,"replyCount":2}
                """;
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/acts/apidojo~tiktok-comments-scraper/run-sync-get-dataset-items", exchange -> {
            byte[] body = ("[" + row + "," + row + "]").getBytes(StandardCharsets.UTF_8);
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        try {
            var client = RestClient.create("http://127.0.0.1:" + server.getAddress().getPort());
            var adapter = new ApifyTikTokCommentAdapter(client, "apidojo~tiktok-comments-scraper", 20);
            assertThat(adapter.listComments("https://www.tiktok.com/@sample/video/123", 20).comments())
                    .singleElement().satisfies(comment -> {
                        assertThat(comment.commentId()).isEqualTo("123");
                        assertThat(comment.text()).isEqualTo("Sản phẩm tốt 👍");
                        assertThat(comment.authorName()).isEqualTo("public-handle");
                        assertThat(comment.authorAvatar()).isNull();
                        assertThat(comment.repliedAt()).isEqualTo(Instant.parse("2026-06-02T21:14:24Z"));
                        assertThat(comment.likeCount()).isEqualTo(3);
                        assertThat(comment.replyCount()).isEqualTo(2);
                    });
        } finally {
            server.stop(0);
        }
    }
}
