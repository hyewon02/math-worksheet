package com.mathworksheet.variant;

import java.nio.file.Path;

import org.springframework.stereotype.Component;

/**
 * 변형 생성과 그림 틀 렌더러 사이의 연결(설계서 9장 "그림 틀"). LLM에게 보여 줄 틀 목록과, LLM이 고른 틀·값으로 그림 그리기.
 * 렌더러가 없으면 틀이 없는 것으로 본다: 그림 속 숫자를 바꿔야 하는 문제는 "변형할 수 없음"이 된다.
 */
@Component
public class FigureTemplateBridge {

    /** @param displayWidth 문제지 단 너비 대비 %(30/50/80/100) */
    public record Drawn(Path file, int displayWidth) {
    }

    /** LLM에게 보여 줄 틀 목록(이름·설명·값). 없으면 빈 문자열 */
    public String catalogText() {
        return "";
    }

    public boolean available(String name) {
        return false;
    }

    /** @throws IllegalArgumentException 없는 틀이거나 값이 범위를 벗어남 */
    public Drawn draw(String name, String paramsJson, Path outPng) {
        throw new IllegalArgumentException("그림 틀이 없습니다: " + name);
    }
}
