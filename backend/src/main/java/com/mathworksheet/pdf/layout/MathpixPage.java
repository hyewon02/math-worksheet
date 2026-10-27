package com.mathworksheet.pdf.layout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Mathpix v3/pdf lines.json의 한 쪽(설계서 4장 "Mathpix에서 실제로 받는 것").
 * 좌표는 쪽 이미지 px(CropBox 기준 약 250dpi), 왼쪽 위 원점. 글자는 원문 그대로다.
 *
 * @param page   파일 안 쪽 번호(1부터)
 * @param width  쪽 이미지 너비(px)
 * @param height 쪽 이미지 높이(px)
 */
public record MathpixPage(int page, int width, int height, List<Line> lines) {

    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * @param type           text, math, section_header, list_item, diagram, page_info, column, table …
     * @param subtype        continues_line_space / continues_line_no_space / continues_line_newline / margin_note … (없으면 "")
     * @param textConfidence 글자 신뢰도(배치 신뢰도가 섞인 confidence는 쓰지 않는다)
     */
    public record Line(String id, String parentId, String type, String subtype, String text, Region region,
                       Integer column, Integer fontSize, double textConfidence) {

        public boolean isContinuation() {
            return subtype.startsWith("continues_line");
        }

        public boolean is(String t) {
            return type.equals(t);
        }

        public boolean hasText() {
            return !text.isBlank();
        }
    }

    public record Region(int x, int y, int width, int height) {

        public int bottom() {
            return y + height;
        }

        public int right() {
            return x + width;
        }

        public boolean contains(Region o) {
            return o.x >= x - 2 && o.y >= y - 2 && o.right() <= right() + 2 && o.bottom() <= bottom() + 2;
        }

        public Region union(Region o) {
            int nx = Math.min(x, o.x);
            int ny = Math.min(y, o.y);
            return new Region(nx, ny, Math.max(right(), o.right()) - nx, Math.max(bottom(), o.bottom()) - ny);
        }
    }

    public static MathpixPage parse(String json) {
        try {
            return parse(JSON.readTree(json));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Mathpix 쪽 원문을 읽을 수 없습니다", e);
        }
    }

    public static MathpixPage parse(JsonNode root) {
        List<Line> lines = new ArrayList<>();
        for (JsonNode l : root.path("lines")) {
            JsonNode r = l.path("region");
            lines.add(new Line(l.path("id").asText(""), l.hasNonNull("parent_id") ? l.get("parent_id").asText() : null,
                    l.path("type").asText(""), l.path("subtype").asText(""), l.path("text").asText(""),
                    new Region(r.path("top_left_x").asInt(), r.path("top_left_y").asInt(), r.path("width").asInt(),
                            r.path("height").asInt()),
                    l.hasNonNull("column") ? l.get("column").asInt() : null,
                    l.hasNonNull("font_size") ? l.get("font_size").asInt() : null,
                    l.path("text_confidence").asDouble(l.path("confidence").asDouble(1))));
        }
        return new MathpixPage(root.path("page").asInt(), root.path("page_width").asInt(), root.path("page_height").asInt(),
                List.copyOf(lines));
    }

    /** id → 줄 */
    public Map<String, Line> byId() {
        Map<String, Line> m = new HashMap<>();
        lines.forEach(l -> m.put(l.id(), l));
        return m;
    }

    /** 이 줄의 조상 중에 이 종류(type 또는 subtype)가 있으면 그 줄 */
    public Line ancestor(Line line, String kind, Map<String, Line> byId) {
        Line c = line.parentId() == null ? null : byId.get(line.parentId());
        while (c != null) {
            if (c.type().equals(kind) || c.subtype().equals(kind)) {
                return c;
            }
            c = c.parentId() == null ? null : byId.get(c.parentId());
        }
        return null;
    }
}
