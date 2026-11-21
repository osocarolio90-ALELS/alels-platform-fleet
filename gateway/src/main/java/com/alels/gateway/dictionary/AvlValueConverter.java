package com.alels.gateway.dictionary;

import java.util.LinkedHashMap;
import java.util.Map;


public class AvlValueConverter {

    public static Map<String, Object> convert(
        Map<String, Object> rawIo,
        String deviceModel
) {
    Map<String, Object> converted = new LinkedHashMap<>();

    if (rawIo == null || rawIo.isEmpty()) {
        return converted;
    }

    DeviceDictionary dictionary =
            DeviceDictionaryLoader.load(deviceModel);

    for (Map.Entry<String, Object> entry : rawIo.entrySet()) {

        String avlId = entry.getKey();
        Object rawValue = entry.getValue();

        AvlDefinition definition =
                dictionary.find(avlId);

        if (definition == null) {
            converted.put(avlId, rawValue);
            continue;
        }

        String key =
                definition.getName()
                        + " ("
                        + avlId
                        + ")";

        /*
         * Special handling:
         * AVL 78 = iButton
         * Preserve original value
         */
        if ("78".equals(avlId)) {

            converted.put(
                    key,
                    String.valueOf(rawValue)
            );

            continue;
        }

        Double numericValue = numericValue(rawValue, definition);
        if (numericValue == null) {
            converted.put(key, rawValue);
            continue;
        }

        double realValue = scale(numericValue, definition.getMultiplier(), 0);

        String value =
                formatValue(
                        realValue,
                        definition.getUnit()
                );

        converted.put(
                key,
                value
        );
    }

    return converted;
}

    /** Interpret signed wire integers using the selected model's documented width; keep source IO untouched. */
    public static Double numericValue(Object value, AvlDefinition definition) {
        if (value == null) return null;
        try {
            if (definition != null && ("HEX".equalsIgnoreCase(definition.getType())
                    || "ASCII".equalsIgnoreCase(definition.getType()))) return null;
            double numeric = value instanceof Number n ? n.doubleValue() : Double.parseDouble(String.valueOf(value));
            if (!Double.isFinite(numeric)) return null;
            if (definition != null && "Signed".equalsIgnoreCase(definition.getType())
                    && definition.getBytes() != null
                    && java.util.Set.of("1", "2", "4").contains(definition.getBytes())
                    && numeric >= 0 && numeric == Math.rint(numeric)) {
                int bits = Integer.parseInt(definition.getBytes()) * 8;
                double range = Math.scalb(1.0, bits);
                if (numeric >= range / 2 && numeric < range) numeric -= range;
            }
            return numeric;
        } catch (NumberFormatException invalidNumeric) {
            return null;
        }
    }

    /** RAW -> documented engineering unit; display-unit conversion belongs after this step. */
    public static double scale(double raw, double multiplier, double offset) {
        if (!Double.isFinite(raw) || !Double.isFinite(multiplier) || !Double.isFinite(offset))
            throw new IllegalArgumentException("AVL numeric conversion must be finite");
        return java.math.BigDecimal.valueOf(raw).multiply(java.math.BigDecimal.valueOf(multiplier))
                .add(java.math.BigDecimal.valueOf(offset)).doubleValue();
    }

    public static String formatEngineering(Number value) {
        return value == null ? null : java.math.BigDecimal.valueOf(value.doubleValue()).stripTrailingZeros().toPlainString();
    }

    private static String formatValue(double value, String unit) {
        String formattedValue = formatEngineering(value);

        if (unit == null || unit.isBlank() || unit.equals("-")) {
            return formattedValue;
        }

        return formattedValue + " " + unit;
    }
}
