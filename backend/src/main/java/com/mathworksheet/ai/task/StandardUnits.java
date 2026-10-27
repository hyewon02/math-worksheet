package com.mathworksheet.ai.task;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 표준 단원 목록(리소스 ai/standard-units.json). 중단원 아래 소단원까지 */
public final class StandardUnits {

    public record Unit(int grade, int semester, String name, List<String> subs) {
    }

    private StandardUnits() {
    }

    public static List<Unit> load() {
        try (InputStream in = StandardUnits.class.getResourceAsStream("/ai/standard-units.json")) {
            JsonNode root = new ObjectMapper().readTree(in);
            List<Unit> out = new ArrayList<>();
            for (JsonNode u : root.path("units")) {
                List<String> subs = new ArrayList<>();
                u.path("subs").forEach(s -> subs.add(s.asText()));
                out.add(new Unit(u.path("grade").asInt(), u.path("semester").asInt(), u.path("name").asText(), List.copyOf(subs)));
            }
            return List.copyOf(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Unit byName(List<Unit> units, String name) {
        return units.stream().filter(u -> u.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("표준 단원이 없습니다: " + name));
    }
}
