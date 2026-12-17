package io.jvmdebate.evaluation;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

public final class AnswerNormalizer {

    private static final Pattern FINAL = Pattern.compile(
        "(?im)^[\\t ]*FINAL[\\t ]*:[\\t ]*([^\\r\\n]+)"
    );

    private AnswerNormalizer() {}

    public static Optional<String> extract(
            String response, String type) {

        if (response == null || response.isBlank()) {
            return Optional.empty();
        }

        
        String[] lines = response.strip().split("\\R");
        var matcher = FINAL.matcher(lines[lines.length - 1]);

        String value = null;

        while (matcher.find()) {
            value = matcher.group(1).trim();
        }

        if (value == null) {
            return Optional.empty();
        }

        if ("CHOICE".equals(type)) {
            value = value.toUpperCase(Locale.ROOT);

            return value.matches("[A-Z]")
                ? Optional.of(value)
                : Optional.empty();
        }

        if (!"NUMERIC".equals(type)) {
            return Optional.empty();
        }

        value = value.replaceFirst(
            "^([+-]?)\\$\\s*", "$1"
        );

        if (!value.matches(
            "[+-]?(?:\\d+|\\d{1,3}(?:,\\d{3})+)(?:\\.\\d+)?"
        )) {
            return Optional.empty();
        }

        try {
            return Optional.of(
                new BigDecimal(value.replace(",", ""))
                    .stripTrailingZeros()
                    .toPlainString()
            );
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
