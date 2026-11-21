"""Exercise the real migration 011 vehicle-type seed in disposable TEMP tables.

Uses standard libpq PGHOST/PGPORT/PGUSER/PGDATABASE/PGPASSWORD environment;
PSQL_PATH optionally selects the installed psql executable. No public data is written.
"""
import os
from pathlib import Path
import subprocess
import sys


def main():
    migration = (Path(__file__).resolve().parents[1] / "migrations/011_master_data_vehicle_register_foundation.sql").read_text(encoding="utf-8")
    start = migration.index("WITH type_seed(type_code, type_name, sort_order)")
    end = migration.index("INSERT INTO vehicle_ownership_types", start)
    seed = migration[start:end]
    create = """
        CREATE TEMP TABLE vehicle_types (
            id BIGSERIAL PRIMARY KEY, type_code TEXT UNIQUE NOT NULL,
            type_name TEXT NOT NULL, sort_order INTEGER, is_active BOOLEAN DEFAULT TRUE,
            deleted_at TIMESTAMPTZ, updated_at TIMESTAMPTZ
        );
    """
    check = """
        DO $$ BEGIN
            IF (SELECT count(*) FROM vehicle_types) <> 20 THEN RAISE EXCEPTION 'Expected 20 types'; END IF;
            IF EXISTS(SELECT 1 FROM vehicle_types GROUP BY LOWER(TRIM(type_name)) HAVING count(*)>1)
            THEN RAISE EXCEPTION 'Repeated seed created duplicate names'; END IF;
        END $$;
    """
    sql = "BEGIN; SET LOCAL search_path=pg_temp;" + create + """
        INSERT INTO vehicle_types(type_code,type_name) VALUES
            ('001',' Passenger Car '),('002','MOTORCYCLE');
    """ + seed + seed + check + """
        DO $$ BEGIN
            IF NOT EXISTS(SELECT 1 FROM vehicle_types WHERE id=1 AND type_code='001' AND type_name=' Passenger Car ')
              OR NOT EXISTS(SELECT 1 FROM vehicle_types WHERE id=2 AND type_code='002' AND type_name='MOTORCYCLE')
            THEN RAISE EXCEPTION 'Existing master identity was changed'; END IF;
        END $$;
        ROLLBACK;
        BEGIN; SET LOCAL search_path=pg_temp;
    """ + create + seed + seed + check + "ROLLBACK;"
    result = subprocess.run([os.environ.get("PSQL_PATH", "psql"), "-X", "-v", "ON_ERROR_STOP=1"],
                            input=sql, text=True, capture_output=True)
    if result.returncode:
        print(result.stdout + result.stderr)
        return result.returncode
    print("PASS: fresh seed and repeated seed after edited codes; 20 unique types, existing identities preserved; TEMP transactions rolled back")
    return 0


if __name__ == "__main__":
    sys.exit(main())
