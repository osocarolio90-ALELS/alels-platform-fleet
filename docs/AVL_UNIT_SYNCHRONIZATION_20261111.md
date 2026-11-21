# AVL dictionary and engineering-unit synchronization — 2026-11-11

## Contract

Preserve received RAW. Interpret signed values according to the selected model's AVL width/type, then apply that AVL's multiplier to obtain its engineering value and source unit. Configuration defaults to that source unit. Optional display conversion operates on the engineering value, never on RAW or on a value already converted for display.

FMC650 IO 68: RAW 51 × 1 = **51 mA**; selecting A produces **0.051 A**. FMC003/FMB003, FMC125/FMB125 and FMC150/FMB150 IO 68 instead declare A × 0.001. Model selection therefore matters even for the same AVL ID.

## Sources and coverage

Official parameter tables used:

- https://wiki.teltonika-gps.com/view/FMC650_Teltonika_Data_Sending_Parameters_ID
- https://wiki.teltonika-gps.com/view/FMC003_Teltonika_Data_Sending_Parameters_ID
- https://wiki.teltonika-gps.com/view/FMC125_Teltonika_Data_Sending_Parameters_ID
- https://wiki.teltonika-gps.com/view/FMC150_Teltonika_Data_Sending_Parameters_ID

| Resource family | Total IDs | IDs in current source | Preserved legacy IDs absent from current source |
| --- | ---: | ---: | ---: |
| FMC650 / ALELS HUB IO | 1449 | 1236 | 213 |
| FMC003 / FMB003 | 680 | 349 | 331 |
| FMC125 / FMB125 | 640 | 640 | 0 |
| FMC150 / FMB150 | 425 | 425 | 0 |

Legacy IDs remain explicitly listed in `legacy_ids_not_reverified`; their history was not reinterpreted by the repair. Footnotes and sensor-dependent formats still require the applicable firmware/capture profile. Dictionary verification does not authorize arbitrary BLE advertisement decoding.

## Changes and paths

- `tools/dictionaries/common.py`: shared extraction; decimal commas, footnote multipliers, multirow headers, widths and signed types are preserved. Unknown multipliers and conflicting duplicate definitions fail validation. Pandas thousands-separator inference is disabled to prevent `0,001` becoming `1`. Required source sections are checked before duplicate-ID consolidation.
- `tools/dictionaries/{fmc003,fmc125,fmc150,fmc650}/generate.py`, their `overrides.json` and `validate.py`: identical generate → apply overrides → duplicate → validate workflow. Original units and model-specific IO 68 contracts are enforced. Verified odometer descriptions establish meters where the table unit is unspecified.
- `tools/dictionaries/fmc650/duplicate_to_alels_hubio.py`: refreshes the existing ALELS HUB resource from the FMC650 contract. `tools/dictionaries/fmc125/README.md` documents the shared workflow.
- `gateway/src/main/resources/device-dictionary/{fmc650,alels_hubio,fmc003,fmb003,fmc125,fmb125,fmc150,fmb150}.json`: refreshed verified fields and added current official IDs while retaining legacy definitions. Corrections include BLE temperature/humidity footnote multipliers, FMC003 fuel rail pressure, FMC650 worktime units and high-voltage battery units/multipliers.
- `gateway/src/main/java/com/alels/gateway/dictionary/{AvlValueConverter,DeviceDictionaryLoader}.java`: decimal engineering calculations without premature two-decimal rounding; dictionary structure/count/multiplier validation.
- `gateway/src/main/java/com/alels/gateway/repository/{TelemetryIoRepository,TelemetryNormalizedRepository,DictionaryImportHistoryRepository}.java`: preserve numeric precision and actual source units; mapping schema version 3 forces existing imports to refresh.
- `gateway/src/main/java/com/alels/gateway/service/{NormalizationEngine,DictionaryMappingGenerator}.java`: use dictionary engineering units and precise scaling; retire obsolete automatic mappings instead of leaving competing active definitions. No generic normalized-field unit fallback.
- `gateway/src/main/java/com/alels/gateway/util/TelemetryNumericNormalizer.java` and `ingestion-service/src/main/java/com/alels/ingestion/util/TelemetryNumericNormalizer.java`: preserve RAW numeric precision; existing HDOP policy remains.
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/configuration/datasource/repository/DeviceWorkspaceDataSourceRepository.java`: Configuration returns engineering numeric values before RAW text.
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/telemetry/service/DeviceWorkspaceTelemetryService.java`: retain engineering precision in DTO values.
- `web-react/src/features/telemetry/device/device-workspace/tabs/telemetry/utils/{telemetry-units,telemetry-value}.ts`: one dimension-aware conversion implementation, preserving SI case such as mW versus MW. Invalid conversions return unavailable instead of relabeling an unchanged number.
- `web-react/src/features/telemetry/device/device-workspace/tabs/configuration/data-source/pages/data-source-display-tab.tsx`: source unit is the default; compatible optional units use the shared conversion contract.
- `web-react/src/features/telemetry/device/device-workspace/tabs/telemetry/pages/telemetry-workspace-tab.tsx`: no RAW fallback after an invalid unit conversion.
- `tools/dictionaries/{test_common,validate_all,synchronize_values}.py`, `database/tests/avl_value_synchronization.py`, `gateway/src/test/java/com/alels/gateway/dictionary/AvlEngineeringUnitTest.java`, existing numeric-normalizer/backend telemetry tests, and `web-react/tests/telemetry-units.test.mjs`: focused regressions. Frontend test loaders also load the shared unit module.

## Local database repair applied

Existing importer classes refreshed the seven registered Teltonika dictionary models. All **4,939 active mappings** were checked against resource units/multipliers. **634 duplicate FMB003 MASTER_DEVICE mappings** were deactivated after canonical mappings existed; history was retained.

Recomputed from preserved RAW: **6,920 telemetry_io rows** and **2,567 telemetry_normalized rows**. RAW payloads, receiver IMEI/company ownership, telemetry IDs, measurement timestamps and BLE payloads were preserved. No migration or table was added.

Pre-repair backup: `gateway/avl-unit-db-backup-20261111.zip` (ignored by Git). It contains mapping/derived-value snapshots for this repair. `tools/dictionaries/synchronize_values.py` defaults to rollback and requires explicit `--apply` to commit; it uses existing PostgreSQL environment variables and only current verified dictionary IDs.

Actual local Configuration repository output was passed through the frontend formatter: FMC650 IO 68 **51 mA → 0.051 A**; FMB125 IO 68 **0 A → 0 A**. This was repository/formatter verification, not authenticated live HTTP/browser verification.

## Validation

| Check | Result |
| --- | --- |
| Gateway Maven install | Success; 54 passed, 3 existing disposable-PostgreSQL tests skipped |
| Backend Maven package | Success; 66 passed |
| Ingestion Maven package | Success; 13 passed |
| Frontend Node regression tests | 37 passed |
| Frontend TypeScript + Vite build | Success; large-chunk warning remains |
| Shared dictionary extraction tests | 3 passed |
| Eight resource dictionaries and four model validators | Passed |
| Four generators with complete cached source exports | Reproduced ID sets/counts, retained legacy IDs |
| PostgreSQL isolated temporary-fixture repair regression | Passed; second run made zero changes |

Build/test logs are in each module's ignored `target/avl-unit-*.log` files. Existing unrelated workspace changes are not part of this audit.

## Runtime boundary

New artifacts are built, and local database corrections are applied. Running gateway, ingestion and backend JVMs still need their existing deployment/restart mechanism to load the new code; frontend must load the updated bundle. No launcher, credentials or environment configuration was invented, and running ingestion was not interrupted. Authenticated live API/card verification remains outstanding. Legacy IDs absent from current sources remain a documented compatibility limitation, not a production-verification claim.
