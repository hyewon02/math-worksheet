package com.mathworksheet.variant;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.figuretemplate.FigureTemplates;

/**
 * 변형 생성과 그림 틀 렌더러 사이의 연결(설계서 9장 "그림 틀"). LLM에게 보여 줄 틀 목록과, LLM이 고른 틀·값으로 그림 그리기.
 * 그림은 LLM이 아니라 코드가 규칙대로 그린다. 값이 틀리면 이유를 돌려줘 LLM이 다시 고르게 한다.
 */
@Component
public class FigureTemplateBridge {

    private static final ObjectMapper JSON = new ObjectMapper();
    /** 2단 문제지 단 너비(cm) */
    public static final double COLUMN_CM = 8.2;

    /**
     * @param displayWidth 문제지 단 너비 대비 %(30/50/80/100)
     * @param widthCm      그린 크기(cm). 문제지에는 이 크기로 넣는다
     */
    public record Drawn(Path file, int displayWidth, double widthCm) {
    }

    private final FigureTemplates templates;

    public FigureTemplateBridge(FigureTemplates templates) {
        this.templates = templates;
    }

    /** LLM에게 보여 줄 틀 목록(이름·설명·값의 JSON 스키마) */
    public String catalogText() {
        StringBuilder s = new StringBuilder();
        for (FigureTemplates.Spec spec : templates.catalog()) {
            s.append("- ").append(spec.name()).append(": ").append(spec.description()).append('\n')
                    .append("  값(JSON 스키마): ").append(spec.paramsJsonSchema()).append('\n');
        }
        return s.toString();
    }

    public boolean available(String name) {
        return templates.catalog().stream().anyMatch(s -> s.name().equals(name));
    }

    /** 그려 보고 틀린 이유를 돌려준다(없으면 null). LLM에게 다시 고르게 할 때 쓴다 */
    public String check(String name, String paramsJson) {
        try {
            Path tmp = Files.createTempFile("figure-check", ".png");
            try {
                draw(name, paramsJson, tmp);
                return null;
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** @throws IllegalArgumentException 없는 틀, 값이 JSON이 아님, 값이 범위를 벗어남 */
    public Drawn draw(String name, String paramsJson, Path outPng) {
        JsonNode params;
        try {
            params = JSON.readTree(paramsJson == null || paramsJson.isBlank() ? "{}" : paramsJson);
        } catch (IOException e) {
            throw new IllegalArgumentException("그림 틀 값이 JSON 객체가 아닙니다: " + e.getMessage());
        }
        if (!params.isObject()) {
            throw new IllegalArgumentException("그림 틀 값은 JSON 객체여야 합니다");
        }
        try {
            Files.createDirectories(outPng.toAbsolutePath().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        FigureTemplates.Rendered r = templates.render(name, params, outPng);
        return new Drawn(r.file(), displayWidth(r.widthCm()), r.widthCm());
    }

    /** 실제 그린 너비에 가까운 문제지 단 너비 비율(원본 그림과 같은 규칙: BookAnalyzer.width) */
    static int displayWidth(double cm) {
        return cm < 4 ? 30 : cm < 7 ? 50 : cm < 10 ? 80 : 100;
    }
}
