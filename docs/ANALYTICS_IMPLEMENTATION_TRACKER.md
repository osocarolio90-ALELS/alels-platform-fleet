# Intelligent Analytics implementation tracker

## Acceptance checkpoint: saved analyses

Historical now requests an atomic server-generated snapshot. Each successful request stores its authenticated user, company, device, IMEI, exact period, timezone offset, chart configuration, original returned observations, versioned descriptive statistics, and six-section summary. Analyze Visible Range creates a separate snapshot. Reports lists the latest 50 personal snapshots and opens saved evidence and summaries. Automatic reruns, revision linkage, export, and persisted diagnostic or correlation findings remain incomplete.

Database decision: reuse device authorization and normalized telemetry; create `analytics_runs` because existing event, profile, and notification tables do not represent immutable snapshots. The eight-parameter ceiling bounds a synchronous run to 80,000 returned timestamps and eight history queries; it is a resource bound rather than a measured performance target. Migration 028 applied on the existing isolated PostgreSQL 18 cluster. A rolled-back SQL fixture confirmed a 35-second snapshot and a non-matching IMEI predicate. This does not verify repository execution or end-to-end authorization. The server was shut down.

Historical cards now stack vertically in the required order. Authenticated browser testing, screenshots, and light/dark visual acceptance remain unvalidated. Rules, Templates, Schedules, AI Inbox, AI Assistant, durable background processing, validated knowledge, and adaptive learning remain incomplete.

### Change inventory for this checkpoint

Added:

- `database/migrations/028_analytics_runs.sql`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/controller/AnalyticsRunController.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsRunService.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/repository/AnalyticsRunRepository.java`
- `backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsRunServiceTest.java`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/subtabs/reports/reports-subtab.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/types/saved-run.ts`

Modified:

- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/pages/analytics-workspace-tab.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/analytics.css`
- `docs/ANALYTICS_IMPLEMENTATION_TRACKER.md`

No files deleted. Apply migration 028 before enabling the saved-run paths in a deployed environment. The full backend Maven suite with the documented Byte Buddy startup agent passed on rerun. New service tests cover rejection of unauthorized device access and duplicate parameters.

## UI alignment and precise time filtering

- The nine requested navigation entries are visible in order. Overview is the default and reads recent device events. Historical contains Relationships and the six-section evidence summary. Rules, Templates, Schedules, Reports, AI Inbox, and AI Assistant explicitly show unavailable states pending their workflows.
- Historical reuses the authorized history API for up to eight numeric parameters and permits intervals up to 90 days. Each request is limited to 10,000 returned timestamps and rejects larger results. Boundaries are inclusive start and exclusive end in vehicle time. The timezone selector offers Jakarta, UTC, and fixed UTC+08:00 and UTC+09:00 offsets. DST zones are outside this implementation.
- Session storage keeps draft preferences within the current browser tab using user, company, role, and device keys. Analysis responses stay in memory. Historical plots support combined and separate modes and an independent visible interval. Analyze Visible Range requests a new analysis in memory. Durable analysis history and revisions remain outstanding.
- Changed `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/pages/analytics-workspace-tab.tsx`, `analytics.css`, `components/historical-chart.tsx`, and `subtabs/relationships/relationships-subtab.tsx` within that feature. Added `utils/analysis-period.ts` and `utils/analysis-period.test.mjs` within the same feature. Changed `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsService.java` to support the 90-day maximum. Updated this tracker. No files removed in this pass.
- The two Node time conversion tests, frontend production build (including typecheck), and full backend Maven suite with the startup agent passed. The temporary storage PostgreSQL bootstrap failed on a WAL rename. Retrying under the workspace succeeded. All migrations 001–027 applied to the disposable PostgreSQL 18 cluster and `to_regclass` confirmed `analytics_notification_reads`. The isolated server was shut down. Authenticated browser checks, tenant isolation in PostgreSQL, and rendered light/dark checks remain unvalidated.

Status as of 2026-12-09. This tracks only evidence observed in this workspace. Existing untracked Analytics Java files and audit manifests predated this work and have been preserved.

| ID | Requirement | Existing implementation / reuse | Target files | Dependencies | Status | Acceptance criteria / test result / blocker |
| --- | --- | --- | --- | --- | --- | --- |
| A00 | Baseline audit | Existing partial audit in `AUDIT_AND_TEST_REPORT.md`; standards and workspace page inspected | This tracker | Full migration and deployment audit | AUDITED | Full baseline audit remains incomplete; no production claim |
| A01 | Analytics tab access | Disabled button, omitted tab type and render branch; reused Device Workspace navigation | `web-react/src/features/telemetry/device/device-workspace/pages/device-workspace-page.tsx` | Analytics tab component | IMPLEMENTED | Typecheck and build passed; rendered browser validation pending |
| A02 | Historical preview | Existing untracked company/device scoped history API and robust statistics files reused; peak-preserving chart added | `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/`; `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/` | Normalized telemetry, received parameter options | IMPLEMENTED | Frontend typecheck/build passed for chart; runtime data and isolation validation pending |
| A02E | Event history | Existing `telemetry_events` reused; device/company/IMEI scoped read endpoint and Events subtab added | `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/{controller,service,repository}/`; `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/subtabs/events/` | Migration 024; device access repository | IMPLEMENTED | Backend targeted tests and frontend typecheck pass; runtime authorization validation pending |
| A02R | Parameter relationships | Bounded history query and new timestamp-aligned Pearson utility reused; two-parameter Relationships subtab added | `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/{controller,engine,service}/`; `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/subtabs/relationships/` | Authorized historical records | IMPLEMENTED | Correlation and relationship service tests and frontend build pass. Correlation is labeled descriptive, never causal; runtime validation pending |
| A03 | Durable real-time and late telemetry processing | No verified implementation | Analytics backend and schema | Full schema audit | NOT_STARTED | Idempotent recovery, revisions and tests required |
| A04 | Rules, diagnosis and knowledge base | Threshold duration and robust statistics utilities exist in untracked code; timestamp-aligned correlation and data quality utilities added; no validated knowledge corpus | Analytics backend and schema | Technical sources and review | IN_PROGRESS | Correlation tests: 3 passed; data quality tests: 2 passed; source-reviewed rules and diagnostic tests still required |
| A05 | Notifications and AI inbox | Warning/Urgent event read state, device bell, unread count and mark-read operations added; AI Inbox absent | `database/migrations/027_analytics_notification_reads.sql`; `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/{controller,repository,service}/`; `web-react/src/features/telemetry/device/device-workspace/components/device-notification-bell.*` | Existing `telemetry_events`, device authorization; test database | IN_PROGRESS | 3 notification service tests pass; migration, browser, direct SQL isolation and offline persistence unvalidated; urgent popup and AI Inbox outstanding |
| A06 | Adaptive learning, feedback and maintenance verification | No verified implementation | Analytics backend and schema | Validated cases | NOT_STARTED | Controlled promotion and outcome tests required |
| A07 | Local LLM and authorized RAG | No verified implementation | Analytics backend and configuration | Hardware, model licensing, local runtime | NOT_STARTED | Runtime, failure isolation and security tests required |
| A08 | Templates, schedules, PDF and Excel | No verified implementation | Analytics frontend/backend and schema | Scheduling and reporting audit | NOT_STARTED | Exports and job recovery tests required |
| A09 | Security, theme, regression and performance | Shared device access reused by partial history API | Analytics APIs and UI | Test environment, browser and database | NOT_STARTED | Cross-tenant, light/dark, regression and benchmark evidence required |

## Database reuse matrix

| Capability | Decision | Evidence / next action |
| --- | --- | --- |
| Historical normalized telemetry | REUSE | Existing `telemetry` and `telemetry_normalized` query in partial Analytics repository |
| Device authorization | REUSE | Existing `TelemetryDeviceRepository.accessById` in partial Analytics service |
| Event history | REUSE | Migration 024 creates `telemetry_events` with company, device, IMEI and event time; new API reads it |
| Source selection | REUSE | Existing normalized parameter metadata and Data Source options endpoint |
| Parameter relationships | REUSE | Two bounded reads from `telemetry_normalized` and `telemetry` using the existing authorized history path; no new table |
| Source profiles | EXTEND only if Analytics-specific versioning is needed | Migration 023 has company-scoped source profiles and per-device assignments; not a substitute for versioned Analytics templates |
| Warning notifications | EXTEND | Existing `telemetry_alerts` and `telemetry_events` hold events; migration 027 adds only per-user read status |
| Threshold rules and rule events | EXTEND / CREATE_NEW | `alert_rules`, `telemetry_alerts`, and `telemetry_events` exist; duration state and revision semantics require a targeted schema and runtime audit before reuse |
| Durable Analytics checkpoints, runs and revisions | CREATE_NEW | Ingestion offsets and DLQ tables are ingestion-specific and do not track Analytics replay or late revisions |
| Versioned Analytics templates | CREATE_NEW | Existing source profiles configure instruments; they do not version Analytics templates or multi-vehicle assignments |
| Schedules, execution history and reports | CREATE_NEW | No matching Analytics tables found in migration scan |
| Knowledge sources, rules and technical review | CREATE_NEW | Dictionary and normalized field tables contain parameter metadata, not validated automotive diagnoses |
| Adaptive profiles, feedback, maintenance and learning cases | CREATE_NEW | No matching versioned Analytics tables found in migration scan |
| Model evaluations and assistant sessions | CREATE_NEW | No matching Analytics model or assistant tables found in migration scan |

These decisions identify missing capabilities; they are not authorization to add unvalidated tables. No schema beyond read status has been added because those workflows and retention rules still need a complete design and isolated migration test.

## Root cause and current correction

The Device Workspace source hardcoded Analytics as a disabled button, excluded `analytics` from the active tab union, and had no Analytics render branch. The correction adds a tab panel using the pre-existing history endpoint and source options endpoint. This is a source-level root cause; deployed asset and browser checks remain open. No local ALELS frontend or backend listener was present when checked, so real telemetry and rendered UI validation were unavailable.

## Resume point

Start an isolated PostgreSQL test instance and apply migration 027; verify the notification queries against authorized and denied company/device/IMEI combinations. Run backend and frontend locally with test credentials, then inspect Analytics navigation, actual telemetry, Events, Relationships, notification read state, device switching, and light/dark rendering. After those gates, design durable Analytics checkpoints, event revisions, rules, knowledge validation, adaptive learning, local LLM/RAG, schedules and reports using the database reuse matrix. Do not treat unvalidated requirements as complete.

## Checks run

- `npm run typecheck`: passed after correcting a nullable selected parameter reference.
- `npm run build`: passed. Vite reported an existing large chunk advisory and stale Browserslist data advisory.
- `git diff --check`: passed.
- `mvn test -q`: produced no test summary during the observation window and was interrupted; backend validation remains open.
- `mvn -Dtest=CorrelationEngineTest test -q`: passed, 3 tests.
- An earlier combined targeted Maven run failed in JUnit discovery (`NoClassDefFoundError` for a class present in `target/classes`). A no-fork run stalled in Mockito agent setup and was interrupted. The subsequent targeted forked run with in-memory stubs passed; these earlier failures are retained as test history.
- No local listener was found on ports 5173, 8080, 8081, 5432 or 3000. Browser, API, database migration and cross-company runtime checks remain NOT_VALIDATED.
- `mvn '-Dtest=AnalyticsNotificationServiceTest,AnalyticsServiceTest,CorrelationEngineTest,DataQualityEngineTest' test -q`: passed, 13 tests; compiled the new backend classes. These tests use in-memory repository stubs and do not prove SQL or database isolation.
- `npm run typecheck`: passed after the notification bell and scoped cache keys were added.
- `mvn '-Dtest=AnalyticsServiceTest,AnalyticsNotificationServiceTest,CorrelationEngineTest,DataQualityEngineTest' test -q`: passed after Relationships integration, 15 tests total (7 service, 3 notification, 3 correlation, 2 data quality).
- `npm run typecheck`: passed after Relationships integration.
- `npm run build`: passed after Relationships and notification integration. Vite emitted its existing large chunk and stale Browserslist advisories.
- Final `npm run build`: passed after the Relationships loading/error state correction.
- A full `mvn test -q` run stalled before producing new reports. Its Surefire dump recorded a Byte Buddy Windows pipe attach error and corrupted fork channel; that run was interrupted.
- Full backend rerun with `-DargLine=-javaagent:<local Byte Buddy agent jar>`: passed, exit code 0. Surefire reports show 14 suites, 83 tests, 0 failures, 0 errors, 0 skipped. The agent path was supplied only on the command line; no project dependency or test configuration was changed.
- Final `git diff --check`: passed (Git reported a CRLF-to-LF working-copy advisory, not a whitespace error).

## Migration 027 rollout notes

Apply only after review and a database backup, using the existing ordered migration runner in an isolated development database first. Verify that `analytics_notification_reads` exists with the expected primary key and that its user/company/device indexes exist. The migration creates one table and one index; it does not alter ingestion tables. Forward recovery is to fix the application or add a subsequent migration. Rollback before production data exists can drop `analytics_notification_reads`; after production use, preserve and export read state before any removal. No migration execution has been performed in this workspace.

## Change inventory

Modified tracked file:

- `web-react/src/features/telemetry/device/device-workspace/pages/device-workspace-page.tsx` — activates Analytics and places the notification bell in the IMEI Workspace header.

New files in this continuation:

- `database/migrations/027_analytics_notification_reads.sql`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/controller/AnalyticsNotificationController.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/repository/AnalyticsNotificationRepository.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsNotificationService.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/engine/CorrelationEngine.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/engine/DataQualityEngine.java`
- `backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/engine/CorrelationEngineTest.java`
- `backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/engine/DataQualityEngineTest.java`
- `backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsServiceTest.java`
- `backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsNotificationServiceTest.java`
- `web-react/src/features/telemetry/device/device-workspace/components/device-notification-bell.tsx`
- `web-react/src/features/telemetry/device/device-workspace/components/device-notification-bell.css`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/components/historical-chart.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/subtabs/events/events-subtab.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/subtabs/relationships/relationships-subtab.tsx`

Extended pre-existing untracked partial implementation:

- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/controller/AnalyticsController.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/repository/AnalyticsRepository.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/analytics/service/AnalyticsService.java`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/pages/analytics-workspace-tab.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/analytics/analytics.css`

No files were deleted from the final workspace state. Earlier untracked manifests and the threshold/statistics utilities were preserved.
