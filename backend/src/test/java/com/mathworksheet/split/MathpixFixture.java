package com.mathworksheet.split;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 테스트용 Mathpix 응답. 실제 응답처럼 원문 text = 원문에 들어간(included) 줄 글자를 구분자 없이 이어 붙인 것.
 * 줄 글자는 실제처럼 앞쪽 줄바꿈을 들고 있게 쓴다("\n04 삼각형…"). 실제 문제집 글자는 넣지 않는다.
 */
public final class MathpixFixture {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final int width;
    private final int height;
    private final List<ObjectNode> lines = new ArrayList<>();

    private MathpixFixture(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public static MathpixFixture page(int width, int height) {
        return new MathpixFixture(width, height);
    }

    /** 원문에 들어가는 글자 줄 */
    public MathpixFixture text(String text, int x, int y, int w, int h) {
        return line("text", text, x, y, w, h, true, 1.0);
    }

    public MathpixFixture text(String text, int x, int y, int w, int h, double confidence) {
        return line("text", text, x, y, w, h, true, confidence);
    }

    public MathpixFixture pageInfo(String text, int x, int y, int w, int h) {
        return line("page_info", text, x, y, w, h, true, 1.0);
    }

    public MathpixFixture diagram(int x, int y, int w, int h) {
        return line("diagram", "", x, y, w, h, false, 0);
    }

    /** 글자를 못 읽은 상자 */
    public MathpixFixture unread(int x, int y, int w, int h) {
        return line("text", "", x, y, w, h, false, 0);
    }

    public MathpixFixture line(String type, String text, int x, int y, int w, int h, boolean included, double confidence) {
        ObjectNode l = JSON.createObjectNode();
        l.put("id", "line" + lines.size());
        l.put("type", type);
        l.put("text", text);
        l.put("included", included);
        l.put("is_handwritten", false);
        l.put("confidence", confidence);
        ArrayNode cnt = l.putArray("cnt");
        cnt.addArray().add(x).add(y);
        cnt.addArray().add(x + w).add(y);
        cnt.addArray().add(x + w).add(y + h);
        cnt.addArray().add(x).add(y + h);
        lines.add(l);
        return this;
    }

    public String json() {
        ObjectNode root = JSON.createObjectNode();
        StringBuilder text = new StringBuilder();
        for (ObjectNode l : lines) {
            if (l.get("included").asBoolean()) {
                text.append(l.get("text").asText());
            }
        }
        root.put("request_id", "test");
        root.put("image_width", width);
        root.put("image_height", height);
        root.put("text", text.toString());
        root.putArray("line_data").addAll(lines);
        return root.toString();
    }

    public OcrPage parse() {
        return OcrPage.parse(json());
    }
}
