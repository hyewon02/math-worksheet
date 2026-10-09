package com.mathworksheet.split;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 사진 1장의 OCR 원문을 줄 단위로 읽은 것(읽기 전용).
 * <p>
 * Mathpix 응답에서 원문에 들어간 줄({@code included=true})의 글자를 순서대로 <b>구분자 없이</b> 이어 붙이면 {@code text}와
 * 글자 하나까지 같다(줄마다 앞쪽 줄바꿈을 들고 있다. 1단계 사진 9장에서 확인). 그래서 문제 본문은 줄 글자를 이어 붙여
 * 만들고, 원문을 다시 쓰지 않는다. {@link #consistent()}가 이 성질을 사진마다 확인한다.
 */
public final class OcrPage {

    /** 원문에 들어가지 않는 묶음 상자(안의 줄이 따로 온다) */
    private static final Set<String> CONTAINER_TYPES = Set.of("column", "table_cell", "table", "diagram", "chart",
            "figure_label");

    /**
     * @param index       line_data 안 위치
     * @param confidence  Mathpix 줄 신뢰도(없으면 1)
     */
    public record Line(int index, String id, String parentId, String type, String text, boolean included,
                       boolean handwritten, double confidence, Box box) {

        /** 문제 본문 후보: 원문에 들어간 줄 중 쪽·소단원 번호(page_info)가 아닌 것 */
        public boolean isContent() {
            return included && !"page_info".equals(type) && box != null;
        }

        public boolean isFigure() {
            return ("diagram".equals(type) || "chart".equals(type)) && box != null;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String text;
    private final int width;
    private final int height;
    private final List<Line> lines;
    private final JsonNode root;

    private OcrPage(String text, int width, int height, List<Line> lines, JsonNode root) {
        this.text = text;
        this.width = width;
        this.height = height;
        this.lines = lines;
        this.root = root;
    }

    public static OcrPage parse(String rawJson) {
        JsonNode root;
        try {
            root = JSON.readTree(rawJson);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("OCR 원문을 읽을 수 없습니다", e);
        }
        List<Line> lines = new ArrayList<>();
        JsonNode data = root.path("line_data");
        for (int i = 0; i < data.size(); i++) {
            JsonNode l = data.get(i);
            lines.add(new Line(i, l.path("id").asText(""), l.hasNonNull("parent_id") ? l.get("parent_id").asText() : null,
                    l.path("type").asText(""), l.path("text").asText(""), l.path("included").asBoolean(false),
                    l.path("is_handwritten").asBoolean(false), l.path("confidence").asDouble(1.0),
                    Box.ofContour(l.path("cnt"))));
        }
        return new OcrPage(root.path("text").asText(""), root.path("image_width").asInt(0),
                root.path("image_height").asInt(0), List.copyOf(lines), root);
    }

    /** 줄 글자를 이어 붙인 것이 원문 text와 같은지. 다르면 본문을 줄 단위로 자를 수 없다 */
    public boolean consistent() {
        StringBuilder joined = new StringBuilder();
        for (Line l : lines) {
            if (l.included()) {
                joined.append(l.text());
            }
        }
        return joined.toString().equals(text);
    }

    /**
     * Mathpix가 글자를 못 읽은 영역: 원문에 들어가지 않았고 글자도 없는 상자. 표·그림 묶음 상자와 그 안의 칸, 안에 읽은 줄이
     * 있는 상자는 뺀다. 나누기 화면에 빗금으로 표시한다(설계서 5장 3단계: 문제 하나를 통째로 못 읽는 경우가 있다).
     */
    public List<Box> unreadBoxes() {
        Map<String, Line> byId = new HashMap<>();
        Map<String, List<Line>> children = new HashMap<>();
        for (Line l : lines) {
            byId.put(l.id(), l);
            if (l.parentId() != null) {
                children.computeIfAbsent(l.parentId(), k -> new ArrayList<>()).add(l);
            }
        }
        List<Box> boxes = new ArrayList<>();
        for (Line l : lines) {
            if (l.included() || !l.text().isEmpty() || l.box() == null || CONTAINER_TYPES.contains(l.type())) {
                continue;
            }
            if (insideTable(l, byId) || hasIncludedDescendant(l, children)) {
                continue;
            }
            boxes.add(l.box());
        }
        return boxes;
    }

    private static boolean insideTable(Line l, Map<String, Line> byId) {
        String p = l.parentId();
        while (p != null && byId.containsKey(p)) {
            Line parent = byId.get(p);
            if ("table".equals(parent.type()) || "table_cell".equals(parent.type())) {
                return true;
            }
            p = parent.parentId();
        }
        return false;
    }

    private static boolean hasIncludedDescendant(Line l, Map<String, List<Line>> children) {
        for (Line c : children.getOrDefault(l.id(), List.of())) {
            if (c.included() || hasIncludedDescendant(c, children)) {
                return true;
            }
        }
        return false;
    }

    public String text() {
        return text;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public List<Line> lines() {
        return lines;
    }

    /** {@link ProblemSplitter}에 넘기는 원래 JSON */
    public JsonNode json() {
        return root;
    }
}
