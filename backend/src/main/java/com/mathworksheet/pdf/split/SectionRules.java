package com.mathworksheet.pdf.split;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 구역(문제가 모인 부분) 판정 규칙(설계서 5장 A-2 "구역 표", 6장 Publisher).
 * <p>
 * 기본 규칙은 출판사를 몰라도 돌아가야 한다(배포 후 개발자가 출판사 설정을 만들지 않는다). 구역 이름에 아래 말이 들어 있으면
 * 연습 구역(뽑기) 또는 활동 구역(빼기)으로 본다. 선생님이 등록 화면의 구역 표에서 고른 값({@code choices})이 기본 규칙보다 앞선다.
 * 연습·활동 어느 쪽 말도 없는 제목은 소단원 제목으로 본다(그 안에서는 "문제 N" 표시가 붙은 문제만 뽑는다).
 *
 * @param choices 구역 이름 → 뽑기 여부(선생님 확인 결과). 이름은 공백을 빼고 비교한다
 */
public record SectionRules(Map<String, Boolean> choices) {

    /** 연습 구역(번호 문제를 뽑는다). 실물 3곳 비교로 정함(E1b) */
    public static final List<String> EXERCISE_WORDS = List.of("점검", "마무리", "평가", "익힘", "해결하기", "확인문제",
            "기초문제", "기본문제", "도전문제", "실력", "서술형", "연습문제", "단원문제", "형성평가");
    /** 활동 구역(빼기). 연습 말보다 먼저 본다("개념 정리"는 점검 안에 있어도 뺀다) */
    public static final List<String> ACTIVITY_WORDS = List.of("개념열기", "생각열기", "개념정리", "활동", "준비", "O,X",
            "OX문제", "프로젝트", "놀이", "탐구", "역량", "이시간에배운내용", "꿈!", "수학+", "융합", "자기평가", "스스로확인하기",
            "모둠", "읽기자료", "더알아보기", "실험실", "동료평가", "점검항목", "스스로평가", "학습계획", "평가기준", "수행과제");

    public enum Kind { EXERCISE, ACTIVITY, LESSON }

    public static SectionRules defaults() {
        return new SectionRules(Map.of());
    }

    public static SectionRules load(Path json) {
        try {
            Map<String, Boolean> raw = new ObjectMapper().readValue(Files.readString(json),
                    new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Boolean>>() { });
            return new SectionRules(raw);
        } catch (IOException e) {
            throw new UncheckedIOException("출판사 설정을 읽을 수 없습니다: " + json, e);
        }
    }

    public static String key(String name) {
        return name.replaceAll("\\s", "");
    }

    public Kind kind(String name) {
        String k = key(name);
        Boolean chosen = choices.entrySet().stream().filter(e -> key(e.getKey()).equals(k)).map(Map.Entry::getValue)
                .findFirst().orElse(null);
        if (chosen != null) {
            return chosen ? Kind.EXERCISE : Kind.ACTIVITY;
        }
        if (ACTIVITY_WORDS.stream().anyMatch(k::contains)) {
            return Kind.ACTIVITY;
        }
        if (EXERCISE_WORDS.stream().anyMatch(k::contains)) {
            return Kind.EXERCISE;
        }
        return Kind.LESSON;
    }
}
