package com.influencer.content.core.application.port.out;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Vị trí đã đẩy sang AI thành công (bảng ai_sync_cursors). Chỉ tiến khi bên AI nhận xong một lô. */
public interface AiSyncCursorPort {

    Optional<Cursor> find(String name);

    void save(String name, Cursor cursor, Instant now);

    record Cursor(Instant at, UUID id) {
        public static final Cursor START = new Cursor(Instant.EPOCH, new UUID(0L, 0L));
    }
}
