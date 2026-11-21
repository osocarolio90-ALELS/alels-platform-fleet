import json
from pathlib import Path


MODEL = "FMC125"

BASE_DIR = Path(__file__).resolve().parent
PROJECT_ROOT = BASE_DIR.parent.parent.parent

DICTIONARY_PATH = (
    PROJECT_ROOT
    / "gateway"
    / "src"
    / "main"
    / "resources"
    / "device-dictionary"
    / "fmc125.json"
)

OVERRIDE_PATH = BASE_DIR / "overrides.json"


REQUIRED_TESTS = {
    "68": {"raw": 51, "expected": 0.051, "unit": "A"},
    "16": {
        "raw": 1000,
        "expected": 1000,
        "unit": "m"
    },
    "66": {
        "raw": 12292,
        "expected": 12.292,
        "unit": "V"
    },
    "67": {
        "raw": 3700,
        "expected": 3.7,
        "unit": "V"
    },
    "181": {
        "raw": 15,
        "expected": 1.5,
        "unit": ""
    },
    "182": {
        "raw": 8,
        "expected": 0.8,
        "unit": ""
    },
    "239": {
        "raw": 1,
        "expected": 1,
        "unit": "-"
    },
    "240": {
        "raw": 0,
        "expected": 0,
        "unit": "-"
    },
    "72": {
        "raw": -123,
        "expected": -12.3,
        "unit": "°C"
    },
    "25": {
        "raw": 3182,
        "expected": 31.82,
        "unit": "°C"
    },
    "86": {
        "raw": 720,
        "expected": 72,
        "unit": "%RH"
    },
    "254": {
        "raw": 123,
        "expected": 1.23,
        "unit": "G or rad"
    },
    "84": {
        "raw": 321,
        "expected": 32.1,
        "unit": "l"
    }
}


def load_json(path):
    if not path.exists():
        raise FileNotFoundError(f"File not found: {path}")

    return json.loads(path.read_text(encoding="utf-8"))


def apply_overrides(dictionary, overrides):
    avl = dictionary.get("avl", {})

    for avl_id, override in overrides.items():
        if avl_id not in avl:
            avl[avl_id] = {}

        avl[avl_id].update(override)

    dictionary["avl"] = avl
    return dictionary


def almost_equal(a, b, tolerance=0.0001):
    return abs(float(a) - float(b)) <= tolerance


def main():
    dictionary = load_json(DICTIONARY_PATH)
    overrides = load_json(OVERRIDE_PATH)
    dictionary = apply_overrides(dictionary, overrides)
    avl = dictionary.get("avl", {})

    print(f"========== {MODEL} DICTIONARY VALIDATOR ==========")
    print(f"Dictionary : {DICTIONARY_PATH}")
    print(f"Overrides  : {OVERRIDE_PATH}")
    print(f"Total AVL  : {len(avl)}")
    print("================================================")
    print()

    failed = 0

    if dictionary.get("model") != MODEL:
        print(f"[FAIL] Dictionary model must be {MODEL}")
        failed += 1

    if dictionary.get("total_avl") != len(avl):
        print("[FAIL] total_avl does not match AVL definition count")
        failed += 1

    if len(avl) != 640:
        print("[FAIL] Expected the verified 640 AVL definitions")
        failed += 1

    fmb_path = DICTIONARY_PATH.with_name("fmb125.json")
    fmb = load_json(fmb_path)
    if fmb.get("model") != "FMB125" or fmb.get("duplicated_from") != MODEL:
        print("[FAIL] FMB125 duplication metadata is invalid")
        failed += 1
    if fmb.get("avl") != avl or fmb.get("total_avl") != len(avl):
        print("[FAIL] Run duplicate_to_fmb125.py after applying FMC125 overrides")
        failed += 1

    import math
    for avl_id, definition in avl.items():
        if not avl_id.isdigit() or not all(definition.get(field) for field in ("name", "bytes", "type", "category")):
            print(f"[FAIL] Incomplete AVL definition: {avl_id}")
            failed += 1
        if not math.isfinite(float(definition.get("multiplier", float("nan")))):
            print(f"[FAIL] Invalid multiplier: {avl_id}")
            failed += 1

    for avl_id, test in REQUIRED_TESTS.items():
        definition = avl.get(avl_id)

        if not definition:
            print(f"[FAIL] AVL {avl_id} not found")
            failed += 1
            continue

        raw = test["raw"]
        expected = test["expected"]
        expected_unit = test["unit"]
        multiplier = float(definition.get("multiplier", 1))
        unit = definition.get("unit", "")
        real = raw * multiplier
        ok_value = almost_equal(real, expected)
        ok_unit = unit == expected_unit
        status = "PASS" if ok_value and ok_unit else "FAIL"

        if status == "FAIL":
            failed += 1

        print(f"[{status}] AVL {avl_id}")
        print(f"       Name       : {definition.get('name')}")
        print(f"       Raw        : {raw}")
        print(f"       Multiplier : {multiplier}")
        print(f"       Real       : {real}")
        print(f"       Expected   : {expected}")
        print(f"       Unit       : {unit}")
        print(f"       Exp Unit   : {expected_unit}")
        print()

    print("================================================")

    if failed == 0:
        print(f"RESULT: PASS - {MODEL} critical dictionary values are valid")
    else:
        print(f"RESULT: FAIL - {failed} validation issue(s) found")
        raise SystemExit(1)

    print("================================================")


if __name__ == "__main__":
    main()
