"""Repair stored engineering values from their preserved RAW, never from an old normalized value.

Uses PGHOST/PGPORT/PGDATABASE/PGUSER/PGPASSWORD and optional PSQL_PATH.
Default mode rolls back; --apply commits. Existing unverified legacy IDs, RAW,
timestamps, IMEI ownership, telemetry IDs and BLE payloads are preserved.
"""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[2]


def contract_rows():
    rows = []
    for path in sorted((ROOT / "gateway/src/main/resources/device-dictionary").glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        legacy = set(data.get("legacy_ids_not_reverified", []))
        for key, entry in data["avl"].items():
            rows.append(dict(dictionary_code=path.stem.upper(), io_id=key, name=entry["name"],
                             unit=entry["unit"], multiplier=entry["multiplier"], width=entry.get("bytes"),
                             kind=entry.get("type"), category=entry["category"], verified=key not in legacy))
    return rows


def sql_for(rows, apply=False):
    payload = json.dumps(rows, ensure_ascii=True).replace("'", "''")
    return """BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='90s';
CREATE TEMP TABLE avl_contract ON COMMIT DROP AS
SELECT * FROM jsonb_to_recordset('""" + payload + """'::jsonb) AS d(
 dictionary_code text,io_id text,name text,unit text,multiplier numeric,width text,kind text,category text,verified boolean);
CREATE UNIQUE INDEX ON avl_contract(dictionary_code,io_id);
CREATE TEMP TABLE io_fix ON COMMIT DROP AS
SELECT i.id,i.telemetry_id,i.raw_value,c.*,
 CASE WHEN LOWER(c.kind) IN ('hex','ascii','text','string') THEN NULL
      WHEN i.raw_value ~ '^[+-]?[0-9]+([.][0-9]+)?([eE][+-]?[0-9]+)?$' THEN i.raw_value::numeric END raw_numeric
FROM telemetry_io i JOIN telemetry t ON t.id=i.telemetry_id AND t.imei=i.imei
JOIN avl_contract c ON c.dictionary_code=UPPER(t.dictionary_code) AND c.io_id=i.io_id WHERE c.verified;
ALTER TABLE io_fix ADD COLUMN interpreted numeric;
UPDATE io_fix SET interpreted=CASE WHEN LOWER(kind)='signed' AND width IN ('1','2','4')
 AND raw_numeric>=power(2::numeric,CASE WHEN width IN ('1','2','4') THEN width::int*8-1 END) AND raw_numeric<power(2::numeric,CASE WHEN width IN ('1','2','4') THEN width::int*8 END)
 THEN raw_numeric-power(2::numeric,CASE WHEN width IN ('1','2','4') THEN width::int*8 END) ELSE raw_numeric END;
WITH fixed AS (
 UPDATE telemetry_io i SET numeric_value=f.interpreted,real_value=f.interpreted*f.multiplier,
 unit=f.unit,multiplier=f.multiplier,io_name=f.name,io_category=f.category FROM io_fix f
 WHERE i.id=f.id AND i.telemetry_id=f.telemetry_id AND i.raw_value IS NOT DISTINCT FROM f.raw_value
 AND (i.numeric_value,i.real_value,i.unit,i.multiplier,i.io_name,i.io_category)
 IS DISTINCT FROM (f.interpreted,f.interpreted*f.multiplier,f.unit,f.multiplier,f.name,f.category)
 RETURNING i.id
) SELECT 'telemetry_io_repaired' action,count(*) rows FROM fixed;
CREATE TEMP TABLE normalized_fix ON COMMIT DROP AS
SELECT n.id,n.telemetry_id,n.raw_value,c.*,
 CASE WHEN LOWER(c.kind) NOT IN ('hex','ascii','text','string')
 AND n.raw_value ~ '^[+-]?[0-9]+([.][0-9]+)?([eE][+-]?[0-9]+)?$' THEN n.raw_value::numeric END raw_numeric
FROM telemetry_normalized n JOIN avl_contract c ON c.dictionary_code=UPPER(n.dictionary_code) AND c.io_id=n.source_io_id
WHERE c.verified;
ALTER TABLE normalized_fix ADD COLUMN interpreted numeric;
UPDATE normalized_fix SET interpreted=CASE WHEN LOWER(kind)='signed' AND width IN ('1','2','4')
 AND raw_numeric>=power(2::numeric,CASE WHEN width IN ('1','2','4') THEN width::int*8-1 END) AND raw_numeric<power(2::numeric,CASE WHEN width IN ('1','2','4') THEN width::int*8 END)
 THEN raw_numeric-power(2::numeric,CASE WHEN width IN ('1','2','4') THEN width::int*8 END) ELSE raw_numeric END;
WITH fixed AS (
 UPDATE telemetry_normalized n SET numeric_value=f.interpreted*f.multiplier,
 text_value=CASE WHEN n.boolean_value IS NOT NULL THEN n.boolean_value::text
                 WHEN f.interpreted IS NOT NULL THEN trim_scale(f.interpreted*f.multiplier)::text ELSE n.raw_value END,
 unit=NULLIF(NULLIF(f.unit,''),'-'),source_name=f.name FROM normalized_fix f
 WHERE n.id=f.id AND n.telemetry_id=f.telemetry_id AND n.raw_value IS NOT DISTINCT FROM f.raw_value
 AND (n.numeric_value,n.text_value,n.unit,n.source_name) IS DISTINCT FROM
 (f.interpreted*f.multiplier,CASE WHEN n.boolean_value IS NOT NULL THEN n.boolean_value::text
  WHEN f.interpreted IS NOT NULL THEN trim_scale(f.interpreted*f.multiplier)::text ELSE n.raw_value END,NULLIF(NULLIF(f.unit,''),'-'),f.name)
 RETURNING n.id
) SELECT 'telemetry_normalized_repaired' action,count(*) rows FROM fixed;
SELECT m.model_code,n.raw_value,n.numeric_value,n.unit FROM telemetry_normalized n
JOIN device_models m ON m.id=n.device_model_id WHERE n.source_io_id='68' ORDER BY n.id DESC LIMIT 3;
""" + ("COMMIT;" if apply else "ROLLBACK;")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    result = subprocess.run([os.environ.get("PSQL_PATH", "psql"), "-X", "-v", "ON_ERROR_STOP=1"],
                            input=sql_for(contract_rows(), args.apply), text=True, capture_output=True, encoding="utf-8")
    print(result.stdout)
    if result.stderr:
        print(result.stderr)
    return result.returncode


if __name__ == "__main__":
    sys.exit(main())
