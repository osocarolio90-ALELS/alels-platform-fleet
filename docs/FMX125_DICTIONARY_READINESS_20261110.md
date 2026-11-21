# FMC125 / FMB125 integration — 10 November 2026

## Scope and result

Added separate FMC125 and FMB125 dictionary resources, each containing 640 AVL IDs extracted from the official FMC125 parameter table. All six sections, IDs, widths, types, units and multipliers were checked. FMB125 shares the same AVL definitions, with a separate registry/model identity. Existing FMC650, FMC003/FMB003, FMC150/FMB150 and ALELS Hub dictionary files were not changed.

Correction after the user's structure review: the FMX125 toolchain now follows generate.py -> apply_overrides.py + overrides.json -> duplicate_to_fmb125.py -> validate.py. Model/dictionary seeds have been consolidated into existing migration 020; the separate 028 file has been removed. This correction does not alter runtime code, existing telemetry, model assignments, company access or configuration.

Structure correction verification: both workflow stages executed successfully; the validator passed 12 critical scaling fixtures and FMC125/FMB125 parity. All 640 AVL definitions in each dictionary were compared before/after and are unchanged (only workflow timestamps/count metadata added). An isolated 640-row HTML fixture confirmed that generate.py writes FMC125 only, leaves FMB125 untouched, and rejects duplicate IDs or unknown multipliers without replacing the output. Both apply/duplicate scripts are identical to the FMC150 equivalents after model-name substitution. The five existing FMX125 gateway regression tests passed (0 failures/errors/skips, Maven BUILD SUCCESS). Migration 020 now lists all seven Teltonika model/dictionary seeds; no database migration was executed again for this correction.

Official source: https://wiki.teltonika-gps.com/view/FMC125_Teltonika_Data_Sending_Parameters_ID

The shell download was denied by the public wiki, so the complete official table was retrieved using the documentation reader, with coverage checked across all table lines. The generator consumed that export; no IDs or multiplier corrections were inferred from another model. The original export remains under ignored gateway/target for diagnostics. Documentation prose was not copied into dictionary descriptions.

## Database verification actually performed

During initial implementation, the now-retired migration 028 was applied to the local database, adding only the two models and their dictionary registry rows. Mapping imports used the existing DictionaryParser/DictionaryMappingGenerator and import history mechanism, restricted to these two models. The current repository now contains these seeds in migration 020 instead; existing local rows are retained without rerunning seeds or deleting data.

| Model | Local model ID | Active mappings | Dictionary |
|---|---:|---:|---|
| FMB125 | 279 | 640 | fmb125.json |
| FMC125 | 280 | 640 | fmc125.json |
| FMC650 (unchanged) | 75 | 1410 | fmc650.json |

Repeated imports left each new model at 640 mappings. No registered IMEI/model assignment, general telemetry, BLE observations, ingestion configuration, TCP listener or ACK handling was changed by deployment commands.

A read-only Java check instantiated the actual DeviceMasterRepository, DeviceRegisterRepository and NormalizedFieldRepository against the local database. Both new models were returned by the master model list, accepted by the register model validator, and selected their own TELTONIKA_AUTO mapping when queried using ALELS_JSON. The bounded durable BLE candidate query was also executed successfully in a read-only transaction.

| IO | FMC125/FMB125 | FMC650 retained |
|---|---|---|
| 80 | Data Mode | Wheel Based Speed |
| 84 | Fuel Level × 0.1, liters | Acceleration Pedal Position, % |
| 86 | BLE Humidity #1 × 0.1, %RH | Engine Total Fuel Used, liters |
| 87 | Total Mileage, meters | Fuel Level, % |
| 385 | Simple Beacon | Manual CAN 15 |
| 548 | Advanced BLE Beacon data | Advanced BLE Advertisement data |

The importer previously selected the normalized field's generic target unit even when the documented source used a different dimension. It now keeps the actual dictionary output unit; it does not label FMX125 liters as percent. The existing model resolver also invalidates its old cached model when the admission snapshot's registered dictionary changes. The existing refresh interval is unchanged (default 60 seconds).

## BLE and Data Received

The existing EyeBeaconParser and EyeBeaconTelemetryNormalizer are reused. No second parser or sensor registry was added. IO 385 is permitted for documented FMB125/FMC125 models, while FMC650 385 stays excluded from BLE interpretation. Tracker model codes are used for that protocol decision, independent of editable display names. IO 385 is included in the existing durable decoded projection for these two models and in the parsed BLE display. Additional Data and RSSI retain source AVL ID and source IMEI/GPS/timestamps.

The six FMX125 tabs follow the official table order: Permanent, Eventual, OBD, OBD OEM, BLE Sensors, CAN adapters; EyeBeacon and EyeSensor tabs remain. The existing FMC650 ordering and Manual CAN 385 display remain intact. No unrelated UI styling was changed.

The user's existing receiver capture profile is retained. Configured one-byte battery and nine-byte EYE Sensor captures use the existing decoder. Unconfigured receivers preserve RAW/Additional Data and return pending measurement status instead of inventing sensor values or physical MACs. Product manufacturer alone does not identify a receiver's capture offsets. No global nine-byte decoder was enabled.

Signed integer interpretation now reuses AvlValueConverter with the selected dictionary's declared width. For example, Codec unsigned wire representation 65413 and ALELS signed value -123 both become -123 before a 0.01 multiplier. HEX/ASCII values are preserved rather than converted into zero. Raw source IO remains untouched.

## Tests

- Python dictionary validation: 2 passed.
- Gateway Maven build/install: BUILD SUCCESS; 54 tests, 51 passed, 3 skipped, no failures/errors. The skipped existing tests require their dedicated disposable PostgreSQL fixture; they were not redirected to the local production/test data database.
- Five FMX125 gateway tests include actual CRC-validated Codec 8E variable IO 548 versus ALELS JSON equality, signed values, model-change cache invalidation, resource/import completeness and source IO preservation.
- Backend Maven package: BUILD SUCCESS; 61 tests passed, no failures/errors/skips. Includes three FMX125 BLE tests and the six-section catalog test.
- Frontend: 28 tests passed, no failures/skips; includes actual server-rendered DataReceivedPanel tab ordering and retention of FMC650 Manual CAN 385.
- Frontend TypeScript + Vite build passed; existing large-chunk warning remains.
- Read-only backend repository/database readiness check passed. This is not an authenticated HTTP/browser test.

## Deployment and remaining validation

The local database seed/mappings are installed. Gateway and backend artifacts are built, but their running processes have not been restarted by this task. Ports 8080 and 5173 were not listening at the final read-only check, and the existing startup environment remains unavailable to this shell. No replacement launcher, secret or runtime configuration was created.

Register/edit the physical tracker model as FMC125 or FMB125 even when traffic uses ALELS WiFi. For a different receiver IMEI, its confirmed capture profile must be configured explicitly using the existing mechanism; no new IMEI was supplied in the confirmation. Codec 8 cannot carry IO IDs above 255; IO 385/548 require Codec 8E or ALELS JSON.

Hardware-to-HTTP-to-browser testing and Kafka end-to-end persistence were not executed. The existing Kafka ingestion path stores raw telemetry/IO and BLE observations; unlike the Direct Database path it does not call gateway TelemetryIoRepository/NormalizationEngine. Normalized general-field persistence on that path is therefore not established by this change. No new ingestion normalizer was introduced. Production verification remains conditional on the actual running pipeline and device test; this report does not claim zero possible bugs or full live production verification.

## Changed files for this task

- gateway/src/main/resources/device-dictionary/fmc125.json
- gateway/src/main/resources/device-dictionary/fmb125.json
- tools/dictionaries/fmc125/generate.py
- tools/dictionaries/fmc125/validate.py
- tools/dictionaries/fmc125/README.md
- tools/dictionaries/fmc125/apply_overrides.py
- tools/dictionaries/fmc125/overrides.json
- tools/dictionaries/fmc125/duplicate_to_fmb125.py
- database/migrations/020_teltonika_protocol_dictionary_registry.sql (model/registry seeds)
- gateway/src/main/java/com/alels/gateway/dictionary/AvlValueConverter.java
- gateway/src/main/java/com/alels/gateway/repository/TelemetryIoRepository.java
- gateway/src/main/java/com/alels/gateway/service/DictionaryMappingGenerator.java
- gateway/src/main/java/com/alels/gateway/service/NormalizationEngine.java
- gateway/src/main/java/com/alels/gateway/service/DeviceModelResolver.java
- gateway/src/test/java/com/alels/gateway/service/Fmx125DictionaryTest.java
- backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/telemetry/service/DeviceParameterGroupCatalog.java
- backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/telemetry/service/DeviceParameterGroupCatalogTest.java
- backend/src/main/java/com/alels/backend/telemetry/ble/service/BleObservationService.java
- backend/src/main/java/com/alels/backend/telemetry/ble/repository/BleObservationRepository.java
- backend/src/test/java/com/alels/backend/telemetry/ble/service/Fmx125BleCompatibilityTest.java
- web-react/src/features/telemetry/device/device-workspace/tabs/data-received/components/data-received-panel.tsx
- web-react/tests/fmx125-data-received.test.mjs
- docs/FMX125_DICTIONARY_READINESS_20261110.md

All preceding uncommitted workspace changes were preserved. No commit or push was performed.
