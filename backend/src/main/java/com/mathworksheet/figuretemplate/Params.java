package com.mathworksheet.figuretemplate;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;

/**
 * 그림 틀 파라미터 읽기. 빠졌거나 범위를 벗어난 값은 {@link IllegalArgumentException}(한국어 문장)을 던진다.
 * 모르는 칸이 있어도 예외다(LLM이 칸 이름을 잘못 쓰면 표시가 조용히 빠지는 것을 막기 위해).
 */
final class Params {

    /** 표시 글자 최대 길이 */
    static final int MAX_LABEL = 12;

    private final String template;
    private final JsonNode node;

    Params(String template, JsonNode node, Set<String> allowed) {
        this.template = template;
        this.node = node == null || node.isNull() ? NullNode.getInstance() : node;
        if (!this.node.isNull() && !this.node.isObject()) {
            throw fail("파라미터는 JSON 객체여야 합니다");
        }
        for (Iterator<String> it = this.node.fieldNames(); it.hasNext(); ) {
            String field = it.next();
            if (!allowed.contains(field)) {
                throw fail("모르는 칸 '" + field + "'이 있습니다(쓸 수 있는 칸: " + String.join(", ", allowed) + ")");
            }
        }
    }

    IllegalArgumentException fail(String message) {
        return new IllegalArgumentException("그림 틀 " + template + ": " + message);
    }

    boolean has(String name) {
        JsonNode v = node.get(name);
        return v != null && !v.isNull();
    }

    double number(String name, double min, double max) {
        if (!has(name)) {
            throw fail("'" + name + "' 값이 필요합니다");
        }
        return number(node.get(name), name, min, max);
    }

    double number(String name, double min, double max, double fallback) {
        return has(name) ? number(name, min, max) : fallback;
    }

    double number(JsonNode v, String name, double min, double max) {
        if (!v.isNumber()) {
            throw fail("'" + name + "'은 숫자여야 합니다");
        }
        double d = v.asDouble();
        if (!Double.isFinite(d) || d < min || d > max) {
            throw fail("'" + name + "'은 " + fmt(min) + " 이상 " + fmt(max) + " 이하여야 합니다(받은 값 " + fmt(d) + ")");
        }
        return d;
    }

    int integer(String name, int min, int max) {
        double d = number(name, min, max);
        if (d != Math.rint(d)) {
            throw fail("'" + name + "'은 정수여야 합니다");
        }
        return (int) d;
    }

    int integer(String name, int min, int max, int fallback) {
        return has(name) ? integer(name, min, max) : fallback;
    }

    boolean bool(String name, boolean fallback) {
        if (!has(name)) {
            return fallback;
        }
        if (!node.get(name).isBoolean()) {
            throw fail("'" + name + "'은 true 또는 false여야 합니다");
        }
        return node.get(name).asBoolean();
    }

    /** 표시 글자. 없으면 null, 빈 글자는 표시 안 함(null) */
    String label(String name) {
        return has(name) ? label(node.get(name), name) : null;
    }

    String label(JsonNode v, String name) {
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isTextual() && !v.isNumber()) {
            throw fail("'" + name + "'은 글자여야 합니다");
        }
        String s = v.asText().strip();
        if (s.length() > MAX_LABEL) {
            throw fail("'" + name + "' 표시 글자는 " + MAX_LABEL + "자까지입니다");
        }
        return s.isEmpty() ? null : s;
    }

    /** 글자 목록(길이 정확히 n). 없으면 n개 모두 null */
    List<String> labels(String name, int n) {
        List<String> out = new ArrayList<>();
        if (!has(name)) {
            for (int i = 0; i < n; i++) {
                out.add(null);
            }
            return out;
        }
        JsonNode v = node.get(name);
        if (!v.isArray() || v.size() != n) {
            throw fail("'" + name + "'은 글자 " + n + "개의 목록이어야 합니다");
        }
        for (JsonNode e : v) {
            out.add(label(e, name));
        }
        return out;
    }

    /** 키가 정해진 글자 객체(예: {"AB": "5 cm"}). 모르는 키는 예외 */
    Map<String, String> labelMap(String name, Set<String> keys) {
        Map<String, String> out = new LinkedHashMap<>();
        if (!has(name)) {
            return out;
        }
        JsonNode v = node.get(name);
        if (!v.isObject()) {
            throw fail("'" + name + "'은 객체여야 합니다(쓸 수 있는 키: " + String.join(", ", keys) + ")");
        }
        for (Iterator<Map.Entry<String, JsonNode>> it = v.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            if (!keys.contains(e.getKey())) {
                throw fail("'" + name + "'에 모르는 키 '" + e.getKey() + "'가 있습니다(쓸 수 있는 키: " + String.join(", ", keys) + ")");
            }
            String label = label(e.getValue(), name + "." + e.getKey());
            if (label != null) {
                out.put(e.getKey(), label);
            }
        }
        return out;
    }

    /** 객체 목록 */
    List<JsonNode> objects(String name, int min, int max) {
        List<JsonNode> out = new ArrayList<>();
        if (!has(name)) {
            if (min > 0) {
                throw fail("'" + name + "' 값이 필요합니다");
            }
            return out;
        }
        JsonNode v = node.get(name);
        if (!v.isArray() || v.size() < min || v.size() > max) {
            throw fail("'" + name + "'은 " + min + "~" + max + "개의 목록이어야 합니다");
        }
        for (JsonNode e : v) {
            if (!e.isObject()) {
                throw fail("'" + name + "'의 항목은 객체여야 합니다");
            }
            out.add(e);
        }
        return out;
    }

    /** 숫자 n개 목록(값 검사는 부르는 쪽) */
    List<JsonNode> numbers(String name, int n) {
        JsonNode v = node.get(name);
        if (v == null || !v.isArray() || v.size() != n) {
            throw fail("'" + name + "'은 숫자 " + n + "개의 목록이어야 합니다");
        }
        List<JsonNode> out = new ArrayList<>();
        v.forEach(out::add);
        return out;
    }

    /** 숫자 목록(0~max개, 값 검사는 부르는 쪽) */
    List<JsonNode> numberList(String name, int max) {
        JsonNode v = node.get(name);
        if (v == null || !v.isArray() || v.size() > max) {
            throw fail("'" + name + "'은 숫자 " + max + "개 이하의 목록이어야 합니다");
        }
        List<JsonNode> out = new ArrayList<>();
        v.forEach(out::add);
        return out;
    }

    /** 객체 칸(예: sides) 안의 값 읽기 */
    Params childOf(String name, Set<String> allowed) {
        if (!has(name) || !node.get(name).isObject()) {
            throw fail("'" + name + "'은 객체여야 합니다");
        }
        return child(node.get(name), name, allowed);
    }

    /** 목록 항목(객체) 안의 값 읽기 */
    Params child(JsonNode object, String name, Set<String> allowed) {
        return new Params(template + " " + name, object, allowed);
    }

    static String fmt(double d) {
        return d == Math.rint(d) && Math.abs(d) < 1e9 ? String.valueOf((long) d) : String.valueOf(d);
    }
}
