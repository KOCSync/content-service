package com.influencer.content.infra.ai;

import com.influencer.content.core.application.port.out.AiScoringPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * {@code POST /api/v1/ingest/posts} body {@code {"posts":[...]}} và
 * {@code POST /api/v1/ingest/orders} body {@code {"kocs":[...]}}. Bên AI ghi đè theo snapshotId / kocId.
 */
public class AiScoringClientAdapter implements AiScoringPort {

    static final String API_KEY_HEADER = "X-Api-Key";

    private final RestClient client;

    AiScoringClientAdapter(RestClient client) {
        this.client = client;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public void ingestPosts(List<AiPostRecord> posts) {
        post("/api/v1/ingest/posts", Map.of("posts", posts));
    }

    @Override
    public void ingestOrders(List<AiKocOrderTotals> totals) {
        post("/api/v1/ingest/orders", Map.of("kocs", totals));
    }

    private void post(String uri, Object body) {
        try {
            client.post().uri(uri)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            // Không đính kèm body phản hồi vào message (có thể dài / chứa dữ liệu)
            throw new AiScoringUnavailableException("AI scoring trả " + e.getStatusCode().value() + " cho " + uri, e);
        } catch (RestClientException e) {
            throw new AiScoringUnavailableException("AI scoring không khả dụng (" + uri + ")", e);
        }
    }
}
