import unittest
from common import definitions, parse_multiplier


class DictionaryExtractionTest(unittest.TestCase):
    def test_comma_decimal_and_sensor_footnotes_are_not_replaced_with_one(self):
        for text, expected in [("0,001", .001), ("0.01*", .01), ("0.1*", .1), ("-", 1), ("50", 50)]:
            self.assertEqual(expected, parse_multiplier(text))
        with self.assertRaises(ValueError):
            parse_multiplier("depends on unknown capture format")

    def test_signed_width_and_unit_survive_multirow_html_headers(self):
        source = '''<h3>Permanent I/O elements</h3><table>
          <tr><th rowspan="2">Property ID in AVL packet</th><th rowspan="2">Property Name</th><th rowspan="2">Bytes</th><th rowspan="2">Type</th><th colspan="2">Value range</th><th rowspan="2">Multiplier</th><th rowspan="2">Units</th><th rowspan="2">Description</th></tr>
          <tr><th>Min</th><th>Max</th></tr>
          <tr><td>68</td><td>Battery Current</td><td>2</td><td>Signed</td><td>-32768</td><td>32767</td><td>0,001</td><td>A</td><td>Current</td></tr></table>'''
        value = definitions(source)["68"]
        self.assertEqual("2", value["bytes"])
        self.assertEqual("Signed", value["type"])
        self.assertEqual("A", value["unit"])
        self.assertEqual(.001, value["multiplier"])

    def test_inconsistent_duplicate_official_id_is_rejected(self):
        source = "### BLE\n68  | Battery Current  | 2  | Unsigned  | 0  | 65535  | 1  | mA  | Current\n68  | Battery Current  | 2  | Unsigned  | 0  | 65535  | 0.001  | A  | Current"
        with self.assertRaisesRegex(ValueError, "Conflicting official"):
            definitions(source)


if __name__ == "__main__":
    unittest.main()
