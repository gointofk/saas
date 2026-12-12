package com.dailyactivity.catalog.application;

import com.dailyactivity.common.ApiException;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ProductPriceCsvParser {
    static final int MAX_FILE_BYTES = 5 * 1024 * 1024;
    static final int MAX_DATA_ROWS = 50_000;
    private static final int MAX_FIELD_CHARS = 4_000;
    static final List<String> HEADERS = List.of(
            "formatVersion", "productId", "sku", "productName", "priceRevision",
            "priceType", "tier", "minQuantity", "currentPrice", "newPrice", "action");

    List<Row> parse(byte[] content) {
        if (content == null || content.length == 0)
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV file is empty.");
        if (content.length > MAX_FILE_BYTES)
            throw ApiException.unprocessable("PRICE_CSV_TOO_LARGE", "The price CSV must not exceed 5 MiB.");
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV must be UTF-8 encoded.");
        }
        if (!text.isEmpty() && text.charAt(0) == '\ufeff') text = text.substring(1);
        List<RawRow> rawRows = tokenize(text);
        if (rawRows.isEmpty())
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV header is missing.");
        Map<String, Integer> columns = header(rawRows.get(0));
        if (rawRows.size() - 1 > MAX_DATA_ROWS)
            throw ApiException.unprocessable("PRICE_CSV_TOO_LARGE",
                    "A price CSV can contain at most 50,000 data rows.");
        List<Row> rows = new ArrayList<>(rawRows.size() - 1);
        for (int i = 1; i < rawRows.size(); i++) {
            RawRow raw = rawRows.get(i);
            if (raw.values().size() != columns.size())
                throw ApiException.badRequest("INVALID_PRICE_CSV",
                        "CSV line " + raw.line() + " has " + raw.values().size()
                                + " columns; expected " + columns.size() + ".");
            Map<String, String> values = new LinkedHashMap<>();
            for (Map.Entry<String, Integer> column : columns.entrySet())
                values.put(column.getKey(), raw.values().get(column.getValue()));
            rows.add(new Row(raw.line(), values));
        }
        if (rows.isEmpty())
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV has no data rows.");
        return rows;
    }

    private Map<String, Integer> header(RawRow row) {
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < row.values().size(); i++) {
            String name = row.values().get(i) == null ? "" : row.values().get(i).trim();
            if (name.isEmpty())
                throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV contains an empty header.");
            if (columns.putIfAbsent(name, i) != null)
                throw ApiException.badRequest("INVALID_PRICE_CSV",
                        "The price CSV header contains duplicate column: " + name + ".");
        }
        for (String required : HEADERS) {
            if (!columns.containsKey(required))
                throw ApiException.badRequest("INVALID_PRICE_CSV",
                        "The price CSV is missing required column: " + required + ".");
        }
        return columns;
    }

    private List<RawRow> tokenize(String text) {
        List<RawRow> rows = new ArrayList<>();
        List<String> values = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean afterQuote = false;
        boolean fieldStarted = false;
        int line = 1;
        int rowLine = 1;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        append(field, '"', line);
                        i++;
                    } else {
                        quoted = false;
                        afterQuote = true;
                    }
                } else {
                    append(field, c, line);
                    if (c == '\n') line++;
                }
                continue;
            }
            if (afterQuote) {
                if (c == ',') {
                    values.add(field.toString());
                    field.setLength(0);
                    afterQuote = false;
                    fieldStarted = false;
                } else if (c == '\r' || c == '\n') {
                    values.add(field.toString());
                    addRow(rows, rowLine, values);
                    values = new ArrayList<>();
                    field.setLength(0);
                    afterQuote = false;
                    fieldStarted = false;
                    if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                    line++;
                    rowLine = line;
                } else if (c == ' ' || c == '\t') {
                    // Excel may leave whitespace after a closing quote.
                } else {
                    throw ApiException.badRequest("INVALID_PRICE_CSV",
                            "CSV line " + line + " has text after a closing quote.");
                }
                continue;
            }
            if (c == ',') {
                values.add(field.toString());
                field.setLength(0);
                fieldStarted = false;
            } else if (c == '\r' || c == '\n') {
                values.add(field.toString());
                addRow(rows, rowLine, values);
                values = new ArrayList<>();
                field.setLength(0);
                fieldStarted = false;
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                line++;
                rowLine = line;
            } else if (c == '"') {
                if (fieldStarted)
                    throw ApiException.badRequest("INVALID_PRICE_CSV",
                            "CSV line " + line + " has an unexpected quote.");
                quoted = true;
                fieldStarted = true;
            } else {
                append(field, c, line);
                fieldStarted = true;
            }
        }
        if (quoted)
            throw ApiException.badRequest("INVALID_PRICE_CSV", "The price CSV contains an unclosed quoted field.");
        if (fieldStarted || field.length() > 0 || !values.isEmpty()) {
            values.add(field.toString());
            addRow(rows, rowLine, values);
        }
        return rows;
    }

    private void append(StringBuilder field, char value, int line) {
        if (field.length() >= MAX_FIELD_CHARS)
            throw ApiException.badRequest("INVALID_PRICE_CSV",
                    "CSV line " + line + " contains a field longer than " + MAX_FIELD_CHARS + " characters.");
        field.append(value);
    }

    private void addRow(List<RawRow> rows, int line, List<String> values) {
        boolean empty = values.stream().allMatch(value -> value == null || value.isEmpty());
        if (!empty) rows.add(new RawRow(line, List.copyOf(values)));
    }

    record Row(int line, Map<String, String> values) {
        String value(String name) {
            String value = values.get(name);
            return value == null ? "" : value.trim();
        }
    }

    private record RawRow(int line, List<String> values) {
    }
}
