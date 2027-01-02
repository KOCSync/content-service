# content-service

Quản lý nội dung draft, bài đã xuất bản, vận chuyển mẫu, kiểm duyệt và KPI cho nền tảng Influencer Marketing.
Là nơi duy nhất lưu video draft, bài đăng MXH và hiệu suất chiến dịch.

## Kiến trúc: Hexagonal, multi-module Gradle

```
apps  ──► api   ──► core
  │                  ▲
  └─────► infra ─────┘
```

| Module  | Vai trò | Nội dung |
|---------|---------|----------|
| `core`  | Domain + application | `ContentDraft`, `PublishedPost`, `PublishingObligation`, `SampleShipment`, domain exceptions; use case (`port.in`), port outbound (`port.out`), `DraftService`, `PostService`. **Pure Java** — không phụ thuộc framework |
| `api`   | Inbound adapter | REST controllers, DTO, `GlobalExceptionHandler` (ProblemDetail), `SecurityConfig` (resource server + RBAC), webhook campaign attribution |
| `infra` | Outbound adapter | JPA/PostgreSQL (17 entities), Liquibase changelog (chạy local), upload-service client (file draft trên Cloudinary), ClamAV virus scan (chưa dùng), Kafka retention event listener, koc-service adapter (resolve, reputation, video query) |
| `apps`  | Bootstrap | `ContentServiceApplication`, `UseCaseConfig`, `application.yml`, Kafka retention config + context test |

`api` và `infra` không thấy nhau; chiều phụ thuộc được Gradle ép ở compile-time.

## API

| Method | Path | Quyền |
|--------|------|-------|
| POST | `/api/v1/content-drafts/from-upload` | KOC — nộp draft bằng `fileId` đã upload qua upload-service |
| PUT | `/api/v1/content-drafts/{id}/file` | KOC — thay file draft đang chờ duyệt |
| GET | `/api/v1/content-drafts/mine` | KOC — danh sách draft của tôi |
| GET | `/api/v1/content-drafts/{id}` | KOC, BUSINESS, ADMIN |
| POST | `/api/v1/content-drafts/{id}/submit` | KOC — nộp draft |
| PUT | `/api/v1/content-drafts/{id}/video-retention-hold` | ADMIN — giữ pháp lý video |
| DELETE | `/api/v1/content-drafts/{id}/video-retention-hold` | ADMIN — bỏ giữ pháp lý |
| GET | `/api/v1/published-posts/campaigns/{id}/final-verify` | BUSINESS — kiểm duyệt cuối |
| GET | `/api/v1/task-view` | KOC — F15 dashboard |
| GET | `/swagger-ui.html` | public (tắt trên k8s mặc định) |

Health: `/actuator/health`. Actuator info: `/actuator/info`.

## Biến môi trường

Xem `.env.example`. Quan trọng:

- `LIQUIBASE_ENABLED` — **mặc định `true`** (schema chưa trong database-migration, app tự migrate).
  Khi có `database-migration/changelog/content/`, set `false`.
- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` — kết nối PostgreSQL.
- `CONTENT_INTERNAL_SECRET` — secret riêng cho nội bộ content-service.
- `CONTENT_WEBHOOK_MASTER_KEY` — master key webhook campaign attribution (không có default — bắt buộc).
- `KOC_BASE_URL` — URL nội bộ koc-service (ví dụ `http://koc-service.dev-koc-service.svc.cluster.local/koc`).
- `KOC_INTERNAL_SECRET` — secret của koc-service (gọi internal API).
- `JWK_SET_URI` — JWKS identity-service (ví dụ `http://identity-service.dev-identity-service.svc.cluster.local/identity/.well-known/jwks.json`).
- `UPLOAD_BASE_URL`, `UPLOAD_INTERNAL_SECRET` — upload-service (file draft trên Cloudinary; service không lưu file trên pod).
- `APP_RETENTION_KAFKA_LISTENER_ENABLED` — mặc định `false` (chưa có Kafka cluster).
- `MODERATION_SERVICE_URL` — moderation-service (job lưu trữ hỏi khiếu nại còn mở). Trống = job giữ mọi file.
  Secret dùng `MODERATION_INTERNAL_SECRET`, không có thì `CONTENT_INTERNAL_SECRET` (cùng giá trị).
- `RETENTION_ENFORCEMENT_ENABLED` — `false` (mặc định) job lưu trữ chỉ đếm + log; `true` mới xoá tệp.
  `DRAFT_VIDEO_CLEANUP_CRON` (mặc định `0 0 3 * * *`), `DRAFT_VIDEO_BATCH_SIZE` (500).
- `CLAMAV_ENABLED` — mặc định `false` (dev; bật khi deploy ClamAV).

## Build & chạy

```bash
./gradlew build                              # compile + test
LIQUIBASE_ENABLED=true ./gradlew :apps:bootRun
./gradlew :apps:bootBuildImage --imageName=content-service   # image local (buildpacks)
```

Image của CI dùng Dockerfile chung trong `ci-workflows`, repo này không có Dockerfile.

## CI/CD

`.github/workflows/ci-dev.yml` chỉ gọi workflow dùng chung `KOCSync/ci-workflows` (`service-ci.yml@main`):

- PR vào `main`: build + test + build thử Docker image.
- Merge vào `main`: push `ghcr.io/<owner>/content-service:<sha>` → bump `application-workload/env/dev/content-service/values.yaml` → ArgoCD sync dev.

Cần secret `GITOPS_TOKEN` trong repo này. Chi tiết và quy ước xem README của `ci-workflows`.

## Ghi chú thiết kế

- Schema (26 changeset YAML) do app tự migrate (`LIQUIBASE_ENABLED=true`). Chưa chuyển sang
  `database-migration` — nợ kỹ thuật.
- Video retention cleanup (`DraftVideoCleanupScheduler`, 3h sáng) dùng batch/keyset, mặc định dry-run
  (`RETENTION_ENFORCEMENT_ENABLED=false`). Hạn xoá `video_delete_after` = sớm nhất của: hoạt động cuối + 90 ngày,
  bài đăng + 30 ngày, campaign kết thúc + 30 ngày (event), KOC xoá hồ sơ + 30 ngày. Đến hạn vẫn giữ nếu: legal hold
  còn hiệu lực, campaign chưa COMPLETED/CANCELLED (campaign-service `/internal/campaigns/{id}/status`), còn khiếu
  nại OPEN/IN_REVIEW (moderation-service `/internal/disputes/active`), KOC còn bài đăng của campaign chưa xác minh
  cuối, hoặc không kiểm được. Xoá qua upload-service `DELETE /internal/files/{id}` (Cloudinary destroy) rồi mới ghi
  `video_deleted_at` + audit `DRAFT_VIDEO_CLEANUP`; xoá lỗi thì lượt sau thử lại.
- Kafka retention listener (koc.profile.deleted / campaign.terminal) mặc định tắt.
- Storage `local` ghi vào thư mục container, không có PVC — dữ liệu mất khi pod restart.
- ClamAV tắt trên dev → không quét virus file upload (rủi ro chấp nhận cho dev).
- Cột base `created_at` / `created_by` / `updated_at` / `updated_by`: JPA auditing điền,
  `*_by` = `sub` của JWT (null khi không có authentication).