package com.mathworksheet.figuretemplate;

import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 그림 틀(설계서 9장 "변형 문제의 그림", "그림 틀 규칙"). 변형 문제의 숫자를 넣어 그림을 600dpi 회색조 PNG로 그린다.
 * <p>
 * 틀 목록({@link #catalog()})의 설명과 파라미터 스키마는 LLM에게 그대로 보여 주는 한국어 글이다. LLM은 틀 이름과 파라미터만
 * 고르고, 그림은 이 코드가 규칙대로 그린다. 범위를 벗어난 값은 {@link IllegalArgumentException}(호출 쪽이 "변형 실패"로 처리).
 * 외부 통신 없이 Java2D만 쓴다.
 */
public interface FigureTemplates {

    /**
     * @param name              틀 이름(예: "sector")
     * @param description       어떤 그림인지(한국어)
     * @param paramsJsonSchema  파라미터 JSON 스키마(각 칸의 뜻과 범위를 description에 한국어로)
     */
    record Spec(String name, String description, String paramsJsonSchema) {
    }

    /**
     * @param file     만든 PNG(600dpi, 회색조)
     * @param widthPx  가로 픽셀
     * @param heightPx 세로 픽셀
     * @param widthCm  인쇄 너비(cm). 원고에는 이 값을 그대로 cm로 넣는다(2단 단 너비 약 8.2cm 이하)
     */
    record Rendered(Path file, int widthPx, int heightPx, double widthCm) {
    }

    List<Spec> catalog();

    /**
     * @throws IllegalArgumentException 모르는 틀 이름, 빠진 값, 범위를 벗어난 값
     */
    Rendered render(String name, JsonNode params, Path outPng);
}
