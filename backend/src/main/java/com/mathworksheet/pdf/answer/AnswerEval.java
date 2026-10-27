package com.mathworksheet.pdf.answer;

import java.util.ArrayList;
import java.util.List;

import com.mathworksheet.pdf.split.SplitEval;

/**
 * 정답 매칭·최종 답 추출 정확도(설계서 11장 1단계 완료 기준). 라벨의 {@code answer}와 비교한다.
 * <p>
 * 비교는 공백·수식 구분자·\mathrm 같은 표기 차이를 빼고 한다(비교용 정규화, 저장하지 않는다).
 * 틀린 답이 답지에 실리는 것이 가장 위험하므로 "뽑았는데 틀림"을 따로 센다.
 */
public final class AnswerEval {

    /**
     * @param withAnswer 정답이 적힌 라벨 수
     * @param found      그 문제의 정답지 답을 찾음
     * @param extracted  최종 답을 규칙으로 뽑음
     * @param correct    뽑은 답이 라벨과 같음
     * @param wrong      뽑은 답이 라벨과 다름(위험)
     */
    public record Report(String file, boolean checked, int withAnswer, int found, int extracted, int correct, int wrong,
                         List<String> wrongCases, List<String> notFound) {
    }

    private AnswerEval() {
    }

    public static Report compare(SplitEval labels, List<AnswerMatcher.Match> matches) {
        int with = 0;
        int found = 0;
        int extracted = 0;
        int correct = 0;
        int wrong = 0;
        List<String> wrongCases = new ArrayList<>();
        List<String> notFound = new ArrayList<>();
        for (SplitEval.Label l : labels.problems()) {
            if (l.answer() == null || l.answer().isBlank()) {
                continue;
            }
            with++;
            AnswerMatcher.Match m = matches.stream()
                    .filter(x -> x.problem().number() == l.number() && x.problem().page() == l.page()
                            && SplitEval.sameKind(x.problem().section(), l.section()))
                    .findFirst().orElse(null);
            String where = l.page() + "쪽 " + l.section() + " " + l.number();
            if (m == null || !m.found()) {
                notFound.add(where);
                continue;
            }
            found++;
            String a = m.finalAnswer().answer();
            if (a == null) {
                continue;
            }
            extracted++;
            if (same(a, l.answer())) {
                correct++;
            } else {
                wrong++;
                wrongCases.add(where + ": 라벨 \"" + l.answer() + "\" / 뽑음 \"" + a + "\"");
            }
        }
        return new Report(labels.file(), labels.checked(), with, found, extracted, correct, wrong, wrongCases, notFound);
    }

    /** 비교용으로만 표기 차이를 지운다 */
    static boolean same(String a, String b) {
        return squash(a).equals(squash(b));
    }

    /**
     * 사람이 적은 라벨("∠a=50°", "1/2")과 Mathpix 표기("\angle a=50^{\circ}", "\frac{1}{2}")를 같게 보기 위한 비교용 변환.
     * 선분·직선 기호(\overline 등)는 글자만 남긴다.
     */
    static String squash(String s) {
        String t = s.replaceAll("\\\\[()\\[\\]]", "").replace("\\mathrm", "").replace("\\text", "").replace("~", "")
                .replace("^{\\circ}", "°").replace("\\circ", "°").replace("\\angle", "∠").replace("\\pi", "π")
                .replace("\\times", "×").replace("\\perp", "⊥").replace("\\left", "").replace("\\right", "")
                .replaceAll("\\\\(overline|overleftrightarrow|overrightarrow|overparen|widehat)", "")
                .replaceAll("\\\\[dt]?frac\\{([^{}]*)}\\{([^{}]*)}", "$1/$2").replace("^{2}", "²").replace("^{3}", "³");
        // 한글 자모: 라벨의 ㄱ(호환 자모)과 Mathpix의 ᄀ(첫소리 자모)를 같게
        t = java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFKC);
        return t.replaceAll("[\\s{}`]", "").replace("//", "∥").replace("/ /", "∥");
    }
}
