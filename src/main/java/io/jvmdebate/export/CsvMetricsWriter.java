package io.jvmdebate.export;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

public final class CsvMetricsWriter {

    private final Path path;
    private final int columns;

    public CsvMetricsWriter(
        Path path, String... headers
    ) throws Exception {

        this.path = path.toAbsolutePath();
        this.columns = headers.length;

        Files.createDirectories(
            this.path.getParent()
        );

        if (!Files.exists(this.path)
                || Files.size(this.path) == 0) {

            append((Object[]) headers);
        }
    }

    private static String escape(Object value) {

        if (value == null) return "";

        if (value instanceof Double d
                && !Double.isFinite(d)) {
            return "";
        }

        String text = String.valueOf(value);

        return "\"" +
            text.replace("\"", "\"\"") +
            "\"";
    }

    public synchronized void append(
        Object... values
    ) throws Exception {

        if (values.length != columns) {
            throw new IllegalArgumentException(
                "CSV column count mismatch"
            );
        }

        String row = Arrays.stream(values)
            .map(CsvMetricsWriter::escape)
            .collect(Collectors.joining(","));

        Files.writeString(
            path,
            row + System.lineSeparator(),
            StandardCharsets.UTF_8,
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND
        );
    }
}