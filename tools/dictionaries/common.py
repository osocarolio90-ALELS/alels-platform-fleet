"""Shared official-table extraction for the existing per-model dictionary workflow."""
import argparse
import json
import re
from pathlib import Path


def clean(value):
    return re.sub(r"\s+", " ", str(value)).strip()


def parse_multiplier(value):
    value = clean(value).replace(",", ".")
    if value in ("", "-", "–", "—"):
        return 1
    value = value.removesuffix("*").strip()
    if value == "acc and braking: 0.01":
        return 0.01
    if not re.fullmatch(r"\d+(?:\.\d+)?", value):
        raise ValueError(f"Unsupported multiplier; do not default to 1: {value!r}")
    return float(value)


def text_rows(text):
    lines = [re.sub(r"^(?:L\d+: ?|\d+\t)", "", line) for line in text.splitlines()]
    section = None
    rows = []
    start = re.compile(r"^\d+\s+\|")
    for index, line in enumerate(lines):
        if line.startswith("### "):
            section = line[4:].strip()
        if not start.match(line):
            continue
        end = index + 1
        while end < len(lines) and not start.match(lines[end]) and not lines[end].startswith("### "):
            end += 1
        cells = [cell.strip() for cell in re.split(r"\s+\|", " ".join(lines[index:end]))]
        if len(cells) < 8:
            raise ValueError(f"Incomplete AVL row: {line}")
        rows.append((section, cells))
    return rows


def html_rows(text):
    import pandas as pd
    from bs4 import BeautifulSoup
    from io import StringIO
    rows = []
    for table in BeautifulSoup(text, "html.parser").select("table"):
        # Teltonika uses decimal commas. Pandas' default thousands="," would
        # silently read 0,001 as 1 before parse_multiplier can validate it.
        frames = pd.read_html(StringIO(str(table)), keep_default_na=False, thousands=None)
        frame = frames[0]
        columns = [clean(" ".join(dict.fromkeys(str(x) for x in c))) if isinstance(c, tuple) else clean(c) for c in frame.columns]
        if not any("property id" in c.lower() for c in columns):
            continue
        if len(columns) < 9 or not any("multiplier" in c.lower() for c in columns):
            raise ValueError("Unexpected official AVL table columns")
        heading = table.find_previous(["h2", "h3"])
        section = clean(heading.get_text(" ", strip=True)).replace("[ edit ]", "").strip() if heading else None
        for row in frame.itertuples(index=False, name=None):
            cells = [clean(c) for c in row]
            if cells[0].isdigit():
                rows.append((section, cells))
    return rows


def definitions(source, rows=None):
    result = {}
    conflicts = []
    for section, cells in rows if rows is not None else (html_rows(source) if "<table" in source.lower() else text_rows(source)):
        key, name, size, kind = cells[:4]
        unit = cells[7]
        definition = dict(name=name, bytes=size, type=kind, unit=unit,
                          multiplier=parse_multiplier(cells[6]), category=section or "OTHER", description="")
        if "*" in cells[6]:
            definition["description"] = "Sensor-dependent multiplier in official table; verify the configured sensor format."
        if key in result:
            old = result[key]
            if any(clean(str(old[f])).lower() != clean(str(definition[f])).lower()
                   for f in ("bytes", "type", "unit", "multiplier")):
                conflicts.append(dict(avl_id=key, first=old, alternate=definition))
            continue
        result[key] = definition
    if not result:
        raise ValueError("No official AVL rows were extracted")
    if conflicts:
        raise ValueError("Conflicting official definitions: " + json.dumps(conflicts, ensure_ascii=True))
    return result


def main(model, url, output):
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", type=Path, help="Cached official HTML or complete documentation-reader text export")
    parser.add_argument("--prune-legacy", action="store_true", help="Explicitly remove older IDs only after a protocol compatibility review")
    args = parser.parse_args()
    if args.source:
        source = args.source.read_text(encoding="utf-8")
    else:
        import requests
        response = requests.get(url, headers={"User-Agent": "Mozilla/5.0"}, timeout=60)
        response.raise_for_status()
        source = response.text
    rows = html_rows(source) if "<table" in source.lower() else text_rows(source)
    current = definitions(source, rows)
    required = {
        "FMC125": {"Permanent I/O elements", "Eventual I/O elements", "OBD elements", "OBD OEM elements", "BLE Sensors I/O elements", "CAN adapters elements"},
        "FMC003": {"Permanent I/O elements", "Eventual I/O elements", "OBD elements", "OBD OEM elements", "ELD", "OEM EV", "BLE Sensors I/O elements"},
        "FMC150": {"Permanent I/O elements", "Eventual I/O elements", "OBD elements", "BLE Sensors I/O elements", "CAN I/O standard elements", "CAN I/O extended elements"},
        "FMC650": {"Permanent I/O elements", "FMS elements", "CAN adapters elements", "Eventual I/O elements", "Manual CAN elements", "Tachograph data elements", "Mobileye elements", "ContiPressureCheck TPMS", "Reefer IO", "TK Transcan IO", "TK Euroscan IO", "TK Touchprint IO", "EV FMS elements", "Cameras/Video", "ISOBUS", "BLE", "EV FMS", "Apache Thermograph"},
    }
    if not required[model].issubset({section for section, cells in rows}):
        raise ValueError("Official source is missing parameter sections; dictionary was not replaced")
    legacy = {}
    if not args.prune_legacy and output.exists():
        old = json.loads(output.read_text(encoding="utf-8"))["avl"]
        legacy = {key: value for key, value in old.items() if key not in current}
    avl = dict(sorted((legacy | current).items(), key=lambda p: int(p[0])))
    result = dict(model=model, source=url, total_avl=len(avl), avl=avl,
                  current_source_avl=len(current), legacy_ids_not_reverified=sorted(legacy, key=int))
    output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"{model}: {len(current)} current official IDs; {len(legacy)} retained legacy IDs; {len(avl)} total")
