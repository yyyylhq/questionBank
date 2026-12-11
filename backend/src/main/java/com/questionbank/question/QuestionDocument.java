package com.questionbank.question;

import java.util.HashSet;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

final class QuestionDocument {
    private static final Set<String> BLOCKS = Set.of("paragraph", "blockMath", "image", "table");
    private static final Set<String> CELL_BLOCKS = Set.of("paragraph", "blockMath", "image");
    private static final Set<String> INLINE = Set.of("text", "hardBreak", "inlineMath");
    private static final Set<String> MARKS = Set.of("bold", "italic", "underline", "subscript", "superscript");
    private static final Set<String> CELLS = Set.of("tableCell", "tableHeader");
    private final StringBuilder text = new StringBuilder();
    private final Set<Long> images = new HashSet<>();
    private int count;

    record Data(String text, Set<Long> images) {}

    static Data read(JsonNode document) {
        var validator = new QuestionDocument();
        validator.node(document, Set.of("doc"));
        return new Data(validator.text.toString().strip(), Set.copyOf(validator.images));
    }

    private void node(JsonNode node, Set<String> allowed) {
        require(node != null && node.isObject() && ++count <= 20000);
        String type = node.path("type").asString("");
        require(allowed.contains(type));
        switch (type) {
            case "doc" -> children(node, BLOCKS, 1, 20000);
            case "paragraph" -> {
                children(node, INLINE, 0, 20000);
                text.append('\n');
            }
            case "text" -> {
                fields(node, Set.of("type", "text", "marks"));
                var value = node.path("text");
                require(value.isString() && !value.asString().isEmpty());
                text.append(value.asString());
                require(text.length() <= 500000);
                if (node.has("marks")) {
                    var marks = node.path("marks");
                    require(marks.isArray() && marks.size() <= MARKS.size());
                    var found = new HashSet<String>();
                    for (var mark : marks) {
                        fields(mark, Set.of("type"));
                        String name = mark.path("type").asString("");
                        require(MARKS.contains(name) && found.add(name));
                    }
                }
            }
            case "hardBreak" -> {
                fields(node, Set.of("type"));
                text.append('\n');
            }
            case "inlineMath", "blockMath" -> {
                var attrs = attrs(node, Set.of("latex"));
                var latex = attrs.path("latex");
                require(latex.isString() && !latex.asString().isBlank() && latex.asString().length() <= 4096);
                text.append(' ');
            }
            case "image" -> {
                var attrs = attrs(node, Set.of("resourceId", "alt"));
                var id = attrs.path("resourceId");
                require(id.isString());
                images.add(id(id.asString()));
                require(!attrs.has("alt") || attrs.path("alt").isString() && attrs.path("alt").asString().length() <= 1000);
                text.append('\n');
            }
            case "table" -> {
                children(node, Set.of("tableRow"), 1, 200);
                grid(node.path("content"));
            }
            case "tableRow" -> children(node, CELLS, 1, 100);
            case "tableCell", "tableHeader" -> {
                fields(node, Set.of("type", "attrs", "content"));
                if (node.has("attrs")) {
                    var attrs = node.path("attrs");
                    fields(attrs, Set.of("colspan", "rowspan", "colwidth"));
                    int colspan = span(attrs, "colspan", 100);
                    span(attrs, "rowspan", 200);
                    if (attrs.has("colwidth")) {
                        var widths = attrs.path("colwidth");
                        require(widths.isArray() && widths.size() == colspan);
                        for (var width : widths) {
                            require(width.isIntegralNumber() && width.asLong() > 0 && width.asLong() <= Integer.MAX_VALUE);
                        }
                    }
                }
                content(node, CELL_BLOCKS, 1, 20000);
            }
            default -> throw new IllegalStateException(type);
        }
    }

    private static void grid(JsonNode rows) {
        boolean[][] occupied = new boolean[rows.size()][100];
        int columns = 0;
        for (int row = 0; row < rows.size(); row++) {
            int col = 0;
            for (var cell : rows.get(row).path("content")) {
                while (col < 100 && occupied[row][col]) col++;
                var attrs = cell.path("attrs");
                int width = span(attrs, "colspan", 100);
                int height = span(attrs, "rowspan", 200);
                require(col + width <= 100 && row + height <= rows.size());
                for (int y = row; y < row + height; y++) {
                    for (int x = col; x < col + width; x++) {
                        require(!occupied[y][x]);
                        occupied[y][x] = true;
                    }
                }
                col += width;
                columns = Math.max(columns, col);
            }
        }
        for (boolean[] row : occupied) {
            for (int col = 0; col < columns; col++) require(row[col]);
        }
    }

    private static int span(JsonNode attrs, String name, int max) {
        if (!attrs.has(name)) return 1;
        var span = attrs.path(name);
        require(span.isIntegralNumber() && span.asLong() >= 1 && span.asLong() <= max);
        return span.asInt();
    }

    private static JsonNode attrs(JsonNode node, Set<String> allowed) {
        fields(node, Set.of("type", "attrs"));
        var attrs = node.path("attrs");
        fields(attrs, allowed);
        return attrs;
    }

    private void children(JsonNode node, Set<String> allowed, int min, int max) {
        fields(node, Set.of("type", "content"));
        content(node, allowed, min, max);
    }

    private void content(JsonNode node, Set<String> allowed, int min, int max) {
        var content = node.path("content");
        if (min == 0 && content.isMissingNode()) return;
        require(content.isArray() && content.size() >= min && content.size() <= max);
        for (var child : content) node(child, allowed);
    }

    private static void fields(JsonNode node, Set<String> allowed) {
        require(node.isObject());
        node.propertyNames().forEach(name -> require(allowed.contains(name)));
    }

    static long id(String value) {
        if (value != null && value.matches("[1-9][0-9]{0,18}")) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException ignored) {
                // The decimal string is outside the signed BIGINT range.
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "记录 ID 无效");
    }

    private static void require(boolean condition) {
        if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "题目文档不符合 V1 契约");
    }
}
