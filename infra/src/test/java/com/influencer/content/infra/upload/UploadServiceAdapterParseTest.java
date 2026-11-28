package com.influencer.content.infra.upload;

import com.influencer.content.core.application.port.out.FileUploadServicePort.UploadedFileInfo;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** JSON mẫu đúng như upload-service InternalFileResponse trả về (trường bytes, originalFilename). */
class UploadServiceAdapterParseTest {

    private static final UUID FILE_ID = UUID.fromString("31fafef9-a3da-4d25-96e4-678210a5b746");

    private final UploadServiceAdapter adapter = new UploadServiceAdapter("http://localhost:1", "test");

    private static String json(long bytes) {
        return """
                {"fileId":"31fafef9-a3da-4d25-96e4-678210a5b746",
                 "ownerUserId":"11111111-1111-1111-1111-111111111111",
                 "purpose":"TASK_SUBMISSION","status":"READY",
                 "originalFilename":"anh.jpg","contentType":"image/jpeg","format":"jpg",
                 "bytes":%d,"durationSec":null,
                 "campaignId":"0d7a411c-3ee1-45b2-bd1a-e61e3498768a",
                 "taskId":"3a7842d2-b349-4ad6-9aa2-75e28e1cde6b",
                 "entityType":null,"entityId":null,
                 "readyAt":"2026-11-29T03:00:00Z","attachedAt":null}
                """.formatted(bytes);
    }

    @Test
    void anhDuoi10MB_docDungBytes() throws Exception {
        UploadedFileInfo info = UploadServiceAdapter.toInfo(FILE_ID, adapter.parseFile(json(81_920)), "u");

        assertThat(info.size()).isEqualTo(81_920);
        assertThat(info.filename()).isEqualTo("anh.jpg");
        assertThat(info.contentType()).isEqualTo("image/jpeg");
        assertThat(info.purpose()).isEqualTo("TASK_SUBMISSION");
    }

    @Test
    void anhTren10MB_docDungBytes() throws Exception {
        long eleven = 11L * 1024 * 1024;
        UploadedFileInfo info = UploadServiceAdapter.toInfo(FILE_ID, adapter.parseFile(json(eleven)), "u");

        assertThat(info.size()).isEqualTo(eleven);
    }

    @Test
    void tenCu_sizeVaFilename_vanDocDuoc() throws Exception {
        UploadFileResponse r = adapter.parseFile(
                "{\"size\":500,\"filename\":\"a.png\",\"contentType\":\"image/png\",\"purpose\":\"TASK_SUBMISSION\"}");

        assertThat(r.bytes()).isEqualTo(500);
        assertThat(r.originalFilename()).isEqualTo("a.png");
    }

    @Test
    void thieuBytes_raSize0() throws Exception {
        UploadedFileInfo info = UploadServiceAdapter.toInfo(FILE_ID,
                adapter.parseFile("{\"purpose\":\"TASK_SUBMISSION\",\"contentType\":\"image/jpeg\"}"), "u");

        assertThat(info.size()).isZero();
    }
}
