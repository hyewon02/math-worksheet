package com.mathworksheet.pdf.split;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 문제 나누기 정확도(설계서 11장 1단계 완료 기준). 라벨(사람이나 개발자가 PDF와 대조해 만든 정답)과 비교한다.
 * <p>
 * 라벨 파일({@code samples/labels-pdf/*.json}, git 제외)은 틀린 것이 나중에 확인되면 고쳐서 다시 잴 수 있게 사람이 읽기 쉬운 JSON이다.
 * 맞음의 기준: 같은 시작 쪽·같은 번호·같은 종류("문제 N" 본문 문제인지 연습 구역 번호인지)의 문제가 있고, 본문이 라벨의
 * 첫머리로 시작한다(공백 무시). 구역 이름은 Mathpix 오탈자("대단운")가 있어 짝 조건에서 빼고 다른 곳만 따로 센다.
 *
 * @param checked 사람이 확인한 라벨인지(아니면 리포트에 "사람 확인 안 함")
 */
public record SplitEval(String file, boolean checked, List<Label> problems) {

    /**
     * @param start 본문 첫머리(10자 안팎). 비우면 첫머리는 비교하지 않는다
     * @param answer 정답(최종 답, 정답지 원문의 표기 그대로). 비우면 정답은 재지 않는다
     * @param note  라벨을 만든 사람의 메모(예: "쪽을 넘어 이어짐")
     */
    public record Label(int page, String section, int number, String start, String answer, String note) {
    }

    public record Report(String file, boolean checked, int labels, int found, int exact, int startMismatch,
                         List<String> missing, List<String> extra, List<String> mismatches) {

        public double recall() {
            return labels == 0 ? 0 : (double) found / labels;
        }

        public double exactRate() {
            return labels == 0 ? 0 : (double) exact / labels;
        }
    }

    public static SplitEval load(Path json) {
        try {
            return new ObjectMapper().readValue(Files.readString(json), SplitEval.class);
        } catch (IOException e) {
            throw new UncheckedIOException("라벨을 읽을 수 없습니다: " + json, e);
        }
    }

    public Report compare(List<ExtractedProblem> predicted) {
        List<String> missing = new ArrayList<>();
        List<String> mismatches = new ArrayList<>();
        Set<ExtractedProblem> used = new HashSet<>();
        int found = 0;
        int exact = 0;
        int startMismatch = 0;
        for (Label l : problems) {
            ExtractedProblem hit = predicted.stream()
                    .filter(p -> !used.contains(p) && p.number() == l.number() && p.page() == l.page()
                            && sameKind(p.section(), l.section()))
                    .findFirst().orElse(null);
            if (hit == null) {
                missing.add(l.page() + "쪽 " + l.section() + " " + l.number());
                continue;
            }
            used.add(hit);
            found++;
            String want = squash(l.start());
            if (want.isEmpty() || squash(hit.body()).startsWith(want)) {
                exact++;
            } else {
                startMismatch++;
                mismatches.add(l.page() + "쪽 " + l.section() + " " + l.number() + ": 라벨 \"" + l.start() + "\" / 결과 \""
                        + first(hit.body()) + "\"");
            }
        }
        List<String> extra = predicted.stream().filter(p -> !used.contains(p))
                .map(p -> p.page() + "쪽 " + p.section() + " " + p.number() + " \"" + first(p.body()) + "\"").toList();
        return new Report(file, checked, problems.size(), found, exact, startMismatch, missing, extra, mismatches);
    }

    /** "문제 N" 본문 문제끼리, 연습 구역 번호끼리 */
    public static boolean sameKind(String a, String b) {
        return "문제".equals(nz(a).strip()) == "문제".equals(nz(b).strip());
    }

    private static String squash(String s) {
        return s == null ? "" : s.replaceAll("\\s", "");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String first(String body) {
        String b = body.replace("\n", " ");
        return b.length() > 20 ? b.substring(0, 20) + "…" : b;
    }
}
