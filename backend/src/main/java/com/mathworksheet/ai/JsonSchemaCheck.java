package com.mathworksheet.ai;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * LLM 답 검사(절대 원칙 2 "결과는 JSON 스키마로 검증"). 쓰는 범위만 지원한다:
 * type(문자열 또는 배열), properties, required, additionalProperties=false, items, enum, minItems, maxItems, minLength.
 */
public final class JsonSchemaCheck {

    private JsonSchemaCheck() {
    }

    public static List<String> errors(JsonNode schema, JsonNode value) {
        List<String> out = new ArrayList<>();
        check(schema, value, "$", out);
        return out;
    }

    private static void check(JsonNode s, JsonNode v, String path, List<String> out) {
        if (v == null || v.isMissingNode()) {
            out.add(path + ": 없음");
            return;
        }
        JsonNode type = s.get("type");
        if (type != null && !typeMatches(type, v)) {
            out.add(path + ": 형식이 " + type + "이 아님");
            return;
        }
        if (s.has("enum")) {
            boolean ok = false;
            for (JsonNode e : s.get("enum")) {
                ok |= e.equals(v);
            }
            if (!ok) {
                out.add(path + ": 정해진 값이 아님(" + v + ")");
            }
        }
        if (v.isTextual() && s.has("minLength") && v.asText().strip().length() < s.get("minLength").asInt()) {
            out.add(path + ": 비어 있음");
        }
        if (v.isObject()) {
            for (JsonNode req : s.path("required")) {
                if (!v.has(req.asText())) {
                    out.add(path + "." + req.asText() + ": 없음");
                }
            }
            JsonNode props = s.path("properties");
            v.fieldNames().forEachRemaining(name -> {
                if (props.has(name)) {
                    check(props.get(name), v.get(name), path + "." + name, out);
                } else if (s.path("additionalProperties").isBoolean() && !s.get("additionalProperties").asBoolean()) {
                    out.add(path + "." + name + ": 정하지 않은 칸");
                }
            });
        }
        if (v.isArray()) {
            if (s.has("minItems") && v.size() < s.get("minItems").asInt()) {
                out.add(path + ": 개수가 " + s.get("minItems").asInt() + "보다 적음");
            }
            if (s.has("maxItems") && v.size() > s.get("maxItems").asInt()) {
                out.add(path + ": 개수가 " + s.get("maxItems").asInt() + "보다 많음");
            }
            if (s.has("items")) {
                for (int i = 0; i < v.size(); i++) {
                    check(s.get("items"), v.get(i), path + "[" + i + "]", out);
                }
            }
        }
    }

    private static boolean typeMatches(JsonNode type, JsonNode v) {
        if (type.isArray()) {
            for (JsonNode t : type) {
                if (one(t.asText(), v)) {
                    return true;
                }
            }
            return false;
        }
        return one(type.asText(), v);
    }

    private static boolean one(String t, JsonNode v) {
        return switch (t) {
            case "object" -> v.isObject();
            case "array" -> v.isArray();
            case "string" -> v.isTextual();
            case "integer" -> v.isIntegralNumber();
            case "number" -> v.isNumber();
            case "boolean" -> v.isBoolean();
            case "null" -> v.isNull();
            default -> false;
        };
    }
}
