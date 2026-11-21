"""Real PostgreSQL regression of RAW-based repairs; only TEMP fixture tables are used."""
from pathlib import Path
import os
import re
import subprocess
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/"tools/dictionaries"))
from synchronize_values import sql_for

contract=[dict(dictionary_code="FMC650",io_id="68",name="Battery Current",unit="mA",multiplier=1,width="2",kind="Unsigned",category="Permanent I/O elements",verified=True),
 dict(dictionary_code="FMB125",io_id="68",name="Battery Current",unit="A",multiplier=.001,width="2",kind="Unsigned",category="Permanent I/O elements",verified=True),
 dict(dictionary_code="FMB125",io_id="25",name="BLE Temperature",unit="°C",multiplier=.01,width="2",kind="Signed",category="BLE",verified=True)]
body=sql_for(contract).removeprefix("BEGIN;").removesuffix("ROLLBACK;")
fixture="""BEGIN;SET LOCAL search_path=pg_temp;
CREATE TEMP TABLE device_models(id bigint,model_code text);
INSERT INTO device_models VALUES(1,'FMC650'),(2,'FMB125');
CREATE TEMP TABLE telemetry(id bigint,imei text,dictionary_code text);
INSERT INTO telemetry VALUES(1,'receiver-650','FMC650'),(2,'receiver-125','FMB125');
CREATE TEMP TABLE telemetry_io(id bigint,telemetry_id bigint,imei text,io_id text,raw_value text,numeric_value numeric,real_value numeric,unit text,multiplier numeric,io_name text,io_category text);
INSERT INTO telemetry_io VALUES(1,1,'receiver-650','68','51',51,51,'mA',1,'Battery Current','Permanent I/O elements'),(2,2,'receiver-125','68','51',51,.05,'A',.001,'Battery Current','Permanent I/O elements'),(3,2,'receiver-125','25','65413',65413,654.13,'°C',.01,'BLE Temperature','BLE');
CREATE TEMP TABLE telemetry_normalized(id bigint,telemetry_id bigint,raw_value text,numeric_value numeric,text_value text,unit text,source_name text,dictionary_code text,source_io_id text,boolean_value boolean,device_model_id bigint);
INSERT INTO telemetry_normalized VALUES(1,1,'51',51,'51','A','Battery Current','FMC650','68',NULL,1),(2,2,'51',.05,'0.05','A','Battery Current','FMB125','68',NULL,2),(3,2,'65413',654.13,'654.13','°C','BLE Temperature','FMB125','25',NULL,2);
"""
check="""DO $$ BEGIN
IF NOT EXISTS(SELECT 1 FROM telemetry_normalized WHERE id=1 AND numeric_value=51 AND unit='mA' AND raw_value='51') THEN RAISE EXCEPTION 'FMC650 unit repair failed';END IF;
IF NOT EXISTS(SELECT 1 FROM telemetry_normalized WHERE id=2 AND numeric_value=.051 AND unit='A' AND raw_value='51') THEN RAISE EXCEPTION 'FMX125 precision lost or double conversion';END IF;
IF NOT EXISTS(SELECT 1 FROM telemetry_normalized WHERE id=3 AND numeric_value=-1.23 AND raw_value='65413') THEN RAISE EXCEPTION 'Signed correction failed';END IF;
IF NOT EXISTS(SELECT 1 FROM telemetry_io WHERE id=2 AND real_value=.051) THEN RAISE EXCEPTION 'IO precision lost';END IF;
END $$;"""
sql=fixture+body+check+"DROP TABLE avl_contract,io_fix,normalized_fix;"+body+check+"ROLLBACK;"
r=subprocess.run([os.environ.get('PSQL_PATH','psql'),'-X','-v','ON_ERROR_STOP=1'],input=sql,capture_output=True,text=True,encoding='utf-8')
if r.returncode:print(r.stdout+r.stderr)
else:
    assert re.search(r'telemetry_normalized_repaired\s*\|\s*0',r.stdout), 'Second normalization was not idempotent'
    assert re.search(r'telemetry_io_repaired\s*\|\s*0',r.stdout), 'Second IO repair was not idempotent'
    print('PASS PostgreSQL: RAW 51 -> 51 mA / 0.051 A; signed RAW 65413 -> -1.23 C; second repair idempotent; TEMP fixtures rolled back')
sys.exit(r.returncode)
