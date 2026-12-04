package com.monei.common.validation;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Deserializador estricto para montos monetarios: acepta únicamente enteros o decimales exactos
 * (como número JSON o cadena decimal) y rechaza notación científica, letras o separadores inválidos.
 */
public class StrictMoneyDeserializer extends JsonDeserializer<BigDecimal> {

    private static final Pattern STRICT_DECIMAL_PATTERN = Pattern.compile("^-?\\d+(\\.\\d+)?$");

    @Override
    public BigDecimal deserialize(JsonParser parser, DeserializationContext context) throws IOException {
        JsonToken token = parser.currentToken();
        if (token == JsonToken.VALUE_NULL) {
            return null;
        }
        if (token != JsonToken.VALUE_NUMBER_INT
                && token != JsonToken.VALUE_NUMBER_FLOAT
                && token != JsonToken.VALUE_STRING) {
            throw InvalidFormatException.from(
                    parser,
                    "El monto debe ser un número decimal válido.",
                    parser.getText(),
                    BigDecimal.class);
        }

        String raw = parser.getText();
        String trimmed = raw == null ? "" : raw.trim();
        if (token == JsonToken.VALUE_STRING && trimmed.isEmpty()) {
            return null;
        }
        if (!STRICT_DECIMAL_PATTERN.matcher(trimmed).matches()) {
            throw InvalidFormatException.from(
                    parser,
                    "El monto debe ser un número decimal válido sin letras ni notación científica.",
                    trimmed,
                    BigDecimal.class);
        }
        return new BigDecimal(trimmed);
    }
}
