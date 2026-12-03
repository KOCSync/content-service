package com.influencer.content.infra.youtube;

import com.influencer.content.core.application.port.in.ManageDraftUseCase;
import com.influencer.content.core.application.port.out.*;
import com.influencer.content.core.domain.model.*;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

@Component
public class YouTubeDraftMediaAdapter implements YouTubeDraftMediaPort {
    private final ManageDraftUseCase drafts;
    private final FileStoragePort storage;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    public YouTubeDraftMediaAdapter(ManageDraftUseCase drafts, FileStoragePort storage) { this.drafts = drafts; this.storage = storage; }
    @Override public byte[] read(ContentDraft draft, long offset, int length) {
        var preview = drafts.preview(draft);
        if (draft.getStatus() != DraftStatus.APPROVED || preview == null || !"video/mp4".equals(preview.contentType())
                || offset < 0 || length < 1 || length > 8 * 1024 * 1024 || offset + length > preview.size()) {
            throw new IllegalArgumentException("Approved draft media is not available");
        }
        try {
            if (draft.getVideoFilePath() != null && !draft.getVideoFilePath().isBlank()) {
                try (InputStream in = storage.open(draft.getVideoFilePath())) { in.skipNBytes(offset); return exact(in, length); }
            }
            URI u = URI.create(preview.url());
            if (!"https".equals(u.getScheme()) || !"api.cloudinary.com".equals(u.getHost()) || u.getPort() != -1
                    || u.getUserInfo() != null || u.getFragment() != null) throw new IllegalArgumentException("Untrusted media source");
            var request = HttpRequest.newBuilder(u).timeout(Duration.ofSeconds(30))
                    .header("Range", "bytes=" + offset + "-" + (offset + length - 1)).GET().build();
            var r = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = r.body()) {
                if (r.statusCode() == 206) {
                    String range = r.headers().firstValue("Content-Range").orElse("");
                    if (!range.equals("bytes " + offset + "-" + (offset + length - 1) + "/" + preview.size())) throw new IOException();
                } else if (r.statusCode() == 200) in.skipNBytes(offset);
                else throw new IOException();
                return exact(in, length);
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException("Media transfer interrupted"); }
        catch (IOException e) { throw new IllegalStateException("Approved media could not be read"); }
    }
    private byte[] exact(InputStream in, int length) throws IOException {
        byte[] bytes = in.readNBytes(length); if (bytes.length != length) throw new EOFException(); return bytes;
    }
}
