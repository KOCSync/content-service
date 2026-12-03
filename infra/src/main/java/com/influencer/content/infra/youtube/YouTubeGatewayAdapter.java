package com.influencer.content.infra.youtube;

import com.influencer.content.core.application.port.out.YouTubeGatewayPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.util.UUID;

@Component
public class YouTubeGatewayAdapter implements YouTubeGatewayPort {
    private final RestClient client;
    public YouTubeGatewayAdapter(@Value("${app.koc.base-url}") String base, @Value("${app.koc.internal-secret}") String secret) {
        if (secret == null || secret.isBlank()) throw new IllegalStateException("KOC internal secret is required");
        var f = new SimpleClientHttpRequestFactory(); f.setConnectTimeout(5000); f.setReadTimeout(60000);
        this.client = RestClient.builder().baseUrl(base).requestFactory(f).defaultHeader("X-Internal-Secret", secret).build();
    }
    private record Request(UUID kocId, UUID accountId, Settings settings, long size, String sessionUrl,
                           long offset, byte[] chunk, String videoId, String startDate, String endDate) {
        @Override public String toString() { return "YouTubeRequest[redacted]"; }
    }
    private record Session(String sessionUrl) { @Override public String toString() { return "YouTubeSession[redacted]"; } }
    private record Rejection(String code, java.time.Instant retryAt) { }
    private <T> T call(String operation, Request request, Class<T> type) {
        try {
            T result = client.post().uri("/api/v1/internal/youtube-posting/" + operation).contentType(MediaType.APPLICATION_JSON)
                    .body(request).retrieve().body(type);
            if (result == null) throw new Failure("INVALID_PROVIDER_RESPONSE", null);
            return result;
        } catch (RestClientResponseException e) {
            String code = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst("X-YouTube-Error");
            if (code != null && code.matches("[A-Z_]{1,64}")) {
                Rejection r;
                try { r = e.getResponseBodyAs(Rejection.class); } catch (RuntimeException ignored) { r = null; }
                throw new Failure(code, r == null ? null : r.retryAt());
            }
            throw new Failure(e.getStatusCode().value() == 403 ? "KYC_REQUIRED" : "UPSTREAM_TEMPORARY", null);
        } catch (RestClientException e) { throw new Failure("UPSTREAM_TEMPORARY", null); }
    }
    @Override public void check(UUID k, UUID a) { call("check", new Request(k,a,null,0,null,0,null,null,null,null), java.util.Map.class); }
    @Override public String initiate(UUID k, UUID a, Settings s, long size) {
        String url = call("init", new Request(k,a,s,size,null,0,null,null,null,null), Session.class).sessionUrl();
        if (url == null || url.isBlank()) throw new Failure("INVALID_PROVIDER_RESPONSE", null);
        return url;
    }
    @Override public Progress probe(UUID k, UUID a, String session, long size) {
        return call("probe", new Request(k,a,null,size,session,0,null,null,null,null), Progress.class);
    }
    @Override public Progress upload(UUID k, UUID a, String session, long size, long offset, byte[] bytes) {
        return call("chunk", new Request(k,a,null,size,session,offset,bytes,null,null,null), Progress.class);
    }
    @Override public Video status(UUID k, UUID a, String video) {
        return call("status", new Request(k,a,null,0,null,0,null,video,null,null), Video.class);
    }
    @Override public java.util.List<AnalyticsDay> analytics(UUID k, UUID a, String video, String start, String end) {
        return java.util.List.of(call("analytics", new Request(k,a,null,0,null,0,null,video,start,end), AnalyticsDay[].class));
    }
}
