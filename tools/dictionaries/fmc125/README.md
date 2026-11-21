# FMC125 / FMB125 dictionary

Source: https://wiki.teltonika-gps.com/view/FMC125_Teltonika_Data_Sending_Parameters_ID

Both resources use the same 640 AVL definitions. The folder and workflow follow FMC003/FMC150: generate FMC125, apply its verified overrides, duplicate to FMB125, then validate. FMB125 retains its own model/dictionary code.

Run the same four stages as the existing model families:

```powershell
python tools/dictionaries/fmc125/generate.py
python tools/dictionaries/fmc125/apply_overrides.py
python tools/dictionaries/fmc125/duplicate_to_fmb125.py
python tools/dictionaries/fmc125/validate.py
```

An optional `--source <official-source-file>` on generate.py accepts a cached official HTML/text export when the wiki blocks automated downloads. The generator writes only fmc125.json. apply_overrides.py and duplicate_to_fmb125.py follow the corresponding FMC150 scripts. overrides.json contains verified voltage, current, DOP, ignition, movement and odometer definitions. The odometer unit follows the official description in meters. The validator checks critical scaling and parity of the resulting FMB125 resource.

The generator validates all six official sections and rejects duplicate IDs and unknown multipliers. Signed widths and official sensor multiplier footnotes remain preserved.

Model/dictionary seeds belong to `database/migrations/020_teltonika_protocol_dictionary_registry.sql`, alongside FMC650, FMC003/FMB003 and FMC150/FMB150. The separate migration 028 has been removed. Existing local FMX125 seed rows and mappings are retained; no database migration needs to be rerun for this folder correction. New deployments use migration 020 and the existing gateway dictionary startup importer.

ALELS JSON is transport, not tracker identity. Register the physical tracker as FMC125/FMB125 and keep its IMEI; do not select ALELS Hub to represent the router. The existing admission refresh defaults to 60 seconds after registration/model changes. Load the new gateway/backend builds before testing.

BLE: the official 125 table defines 385 (simple Beacon) and 548 (advanced). It does not define 10500; no 10500 dictionary entry is invented. Existing support for FMC650 10500 is retained. The existing parser handles source IO and Additional Data; captured one-/nine-byte measurements still require the receiver's explicit capture profile. Full documented Teltonika advertisements use their existing validated decoder.

All per-model generators now use ../common.py for extraction and decimal/footnote validation; their generate -> override -> duplicate -> validate workflow is unchanged. Older IDs absent from the current page are retained and explicitly listed as not reverified. Run python -B tools/dictionaries/validate_all.py for the complete resource contract audit.
