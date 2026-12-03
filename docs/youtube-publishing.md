# YouTube publishing implementation notes

User-approved scope (2026-12-03): publish an approved draft to multiple platforms,
with independent provider jobs/posts/status/metrics per platform. YouTube publishing
uses a durable queue, resumable upload, PT quota reset waiting, and backend-owned
OAuth scopes/tokens. The current Sandbox KYC demo policy remains authorized; a
declined KYC must still block initiation and resumed operations.

## Service boundaries

- koc-service owns encrypted OAuth grants, Google transport and atomic quotas for
  the Google project. Existing users re-consent using posting-authorize-url for
  youtube.upload and yt-analytics.readonly in addition to youtube.readonly.
- content-service authorizes the KOC/campaign/draft, reserves a platform-specific
  post, persists a unique YouTube job and encrypted resumable URI, and streams
  bounded 8 MiB chunks through the authenticated KOC internal API. Tokens never
  leave KOC. Worker checks the existing resumable session before sending bytes.
  Existing post compliance must reach VERIFIED before any Google upload starts;
  PENDING_CHECK waits in the queue, while INVALID blocks publishing.
- Frontend presents one YouTube action per approved draft, account/title/description/
  privacy/children/paid-promotion/consent fields, progress, quota reset time and
  reauthorization/recovery. The upload continues when the browser closes.
- Data API counters use existing post snapshots; Analytics is separately dated,
  cached and persisted, without invented zeros when provider reports are delayed.

## Deployment rules

Back up the serving databases and verify that backup before schema migration/rollout.
KOC changeset 20261203010000 must match the central database-migration copy.
Content still owns its Liquibase migrations at startup; central repo has no
content changelog. Do not change that lifecycle as part of this feature.

Default publishing flags remain false until migrations and configuration are
ready. KOC uses YOUTUBE_PUBLISHING_ENABLED, YOUTUBE_UPLOAD_DAILY_LIMIT (90 default),
YOUTUBE_READ_DAILY_LIMIT (9000), and a shared project key (default Google client
project-number prefix). Limits must match the actual Console quota. The upload,
read and Analytics counters are separate and shared across replicas/KOCs.
Daily reset uses America/Los_Angeles, including daylight saving time.

Upload session URIs are credentials: encrypt at rest and never expose them in UI,
URLs, errors or logs. Content can derive its session-state encryption key from the
existing TIKTOK_MEDIA_SIGNING_KEY with a distinct purpose, or accept a separate
YOUTUBE_UPLOAD_STATE_KEY. Do not commit any value. Google client credentials stay
in existing koc-secrets. Do not reset a session after an ambiguous final upload;
probe it or require reconciliation to prevent duplicate public videos.

The old UNIQUE(draft_id) changes to UNIQUE(draft_id,platform). Rollback cannot
restore the old constraint while multi-platform rows exist; never delete posts to
force rollback. UI/manual publishing selection must include platform as well as
draft. Cross-posting the same deliverable does not increment its shipment obligation
a second time or block just because its first confirmed platform fulfilled that
obligation. Unrelated drafts still obey the existing obligation/deadline gates.
Preserve all existing TikTok behavior and source provenance.

## Finalization recovery

An uploaded video and a confirmed campaign post are separate stages. Once a job
has a video ID, workers only query its processing/privacy and finish campaign
confirmation; they do not reopen an upload session or reread expired draft media.
Existing ownership, KYC, approval and compliance checks still apply.

Legacy FAILED jobs are recovered automatically only when their error is
DRAFT_OR_POST_CONFLICT and their video ID is valid. A leased claim moves the same
job to PROCESSING. A matching, already-confirmed URL becomes PUBLISHED without
another confirmation or counter update. A different URL or persistent conflict
becomes ACTION_REQUIRED / FINALIZATION_CONFLICT, outside automatic recovery.
Transient failures retain the same video ID and use the existing bounded retry.
Other failed or uncertain upload attempts are not restarted automatically.

The website polls recoverable jobs, distinguishes uploaded/pending confirmation
from PUBLISHED, refreshes campaign post data after completion and hides manual
YouTube link entry while the automatic job is active. Existing GET/start/retry
routes and response fields are unchanged. This recovery requires no migration or
new Secret; deploy Content before the matching website update.

## Verification and rollout

Manual confirmation writes the post URL, obligation counter, retention and audit
in one transaction, with row locks for concurrent retries. Repeating the same
confirmed URL returns its existing result without another counter increment.
No-shipment campaigns never query a shipment with a null ID.

Legacy no-shipment confirmations could leave an obligation credited while the URL
write failed. A verified, owned video may consume an existing orphan credit only
before the original deadline, while the obligation is not breached, and only when
stored credit exceeds the number of distinct confirmed drafts for that obligation.
This does not reset/reopen obligations or increase their counters. The recovery
is recorded in the confirmation audit; unrelated fulfilled obligations remain gated.

- OAuth grants, resumable transport, atomic quotas, durable queue, encrypted state,
  Analytics persistence/API/UI and per-platform post selection are implemented.
- Full KOC regression suite: 136 passed, followed by two additional internal-secret
  API tests and a successful PostgreSQL quota/migration rerun. Production JAR built.
- Full Content regression suite: 392 passed, followed by an additional Analytics
  tenant-isolation test and successful queue/Analytics PostgreSQL rerun. JAR built.
- Frontend production build and eight existing KYC browser contracts passed.
  YouTube browser contracts cover posting, persistence, quota, uncertain requests,
  manual confirmation, scope/KYC denial and token reauthorization. These use
  intercepted provider/API fixtures, not a real Google upload.
- Central migration lint: nine databases, zero errors; KOC migration copies match.
  New changesets are additive and no previously deployed changeset was edited.
- Rollout order: verified backups of both serving databases; central KOC migration;
  compatible KOC and Content images (Content runs its own migration); enable both
  publishing flags; website image. The prepared GitOps branch enables both flags,
  so merge it only after these prerequisites. Never change signing/encryption keys
  while resumable jobs exist. Prefer a forward schema fix; retain upload history.
- Enable YouTube Data API v3 and YouTube Analytics API in the OAuth project. Add
  youtube.upload and yt-analytics.readonly to consent configuration. KOCs explicitly
  grant posting permissions from the website before any upload can start.
- Production backup verification, migration, rollout and actual Google authorization/
  upload/processing/metrics E2E remain pending. No real video was uploaded by tests.
- Branches are feature/youtube-publishing in KOC, website, central migration and
  the isolated content worktree at .tmp-content-youtube. Original content-service
  checkout had tracked generated build/cache changes and was not cleaned/reverted.

Quota references checked 2026-12-03: Google's current dedicated videos.insert
bucket is 100 calls/day and 100/minute by default, independently of the 10,000
daily units for other Data API methods. The app defaults below that upload ceiling;
configure against the actual Cloud Console quotas, including other API clients.
Google currently permits public/unlisted uploads within quota without a quota audit;
OAuth consent verification and provider/channel restrictions still apply.

- https://developers.google.com/youtube/data/determine_quota_cost
- https://developers.google.com/youtube/data/guides/quota_and_compliance_audits
- https://developers.google.com/youtube/data/guides/using_resumable_upload_protocol
