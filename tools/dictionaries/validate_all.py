"""Validate the shared RAW -> AVL engineering-unit contract for all shipped models."""
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DIRECTORY = ROOT / "gateway/src/main/resources/device-dictionary"


def main():
    dictionaries = {}
    for path in sorted(DIRECTORY.glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        avl = data["avl"]
        legacy = set(data.get("legacy_ids_not_reverified", []))
        assert data["total_avl"] == len(avl), path
        for key, entry in avl.items():
            assert key.isdigit() and entry["name"] and isinstance(entry["unit"], str), (path, key)
            assert isinstance(entry["multiplier"], (float, int)) and math.isfinite(entry["multiplier"]), (path, key)
            if key not in legacy:
                assert entry.get("bytes") and entry.get("type"), (path, key, "Verified source width/type missing")
        dictionaries[path.stem] = data
        print(f"PASS {path.stem}: {len(avl)} AVL; {len(data.get('legacy_ids_not_reverified', []))} legacy IDs not present in current source")
    for series in ("003", "125", "150"):
        assert dictionaries["fmc" + series]["avl"] == dictionaries["fmb" + series]["avl"], series
    assert dictionaries["fmc650"]["avl"] == dictionaries["alels_hubio"]["avl"]
    for model, data in dictionaries.items():
        current = data["avl"]["68"]
        assert (current["unit"], current["multiplier"]) == (("mA", 1) if model in ("fmc650", "alels_hubio") else ("A", .001)), model
    print("PASS all model pairs, Battery Current unit/multiplier contracts and finite definitions")


if __name__ == "__main__":
    main()
