package com.mathworksheet.pdf.answer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.ExtractedProblem;
import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.ExtractedProblem.Markers;

/** 가짜 정답지 줄 데이터로 머리·번호·붙은 번호·짝짓기를 확인한다(출판사 글은 쓰지 않는다) */
class AnswerKeyParserTest {

    static final class Page {
        final List<Line> lines = new ArrayList<>();
        final List<TextLine> layer = new ArrayList<>();
        int y = 100;
        int id;

        Page add(String type, String subtype, String text, int font) {
            lines.add(new Line("a" + (++id), null, type, subtype, text, new Region(200, y, 600, 40), 1, font, 1));
            y += 60;
            return this;
        }

        Page text(String t) {
            return add("text", "", t, 28);
        }

        /** 방금 줄과 같은 높이의 오른쪽 칸 */
        Page beside(String subtype, String t) {
            y -= 60;
            lines.add(new Line("a" + (++id), null, "text", subtype, t, new Region(900, y, 300, 40), 1, 28, 1));
            y += 60;
            return this;
        }

        Page title(String t) {
            return add("section_header", "", t, 40);
        }

        /** 방금 줄 자리의 글자 층(띄어 쓴 번호) */
        Page layer(String t) {
            Region r = lines.getLast().region();
            double s = 600.0 / 2000;
            layer.add(new TextLine(t, r.x() * s, r.y() * s, 100, 10));
            return this;
        }

        AnswerKeyParser.PageInput input(int page) {
            return new AnswerKeyParser.PageInput(new MathpixPage(page, 2000, 2600, List.copyOf(lines)),
                    new PageText(page, 600, 780, List.copyOf(layer)));
        }
    }

    static ExtractedProblem problem(String section, int number, int printed) {
        return new ExtractedProblem(null, section, number, "" + number, 1, printed, "본문",
                new Markers(MarkerKind.NONE, 0, false), null, false, null, List.of(), List.of(1), 1, List.of());
    }

    @Test
    void 이름과_쪽_범위_머리_아래의_번호별_답을_읽는다() {
        Page p = new Page().text("문제 / 연습 190쪽~196쪽").text("01 \\(\\angle \\mathrm{B}\\)").text("02 27개")
                .title("마무리").text("172~174쪽").text("1 (1) 5").text("2 12 cm");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));

        assertThat(e).extracting(AnswerEntry::number).containsExactly(1, 2, 1, 2);
        assertThat(e.get(0).name()).isEqualTo("문제 / 연습");
        assertThat(e.get(0).pageFrom()).isEqualTo(190);
        assertThat(e.get(0).pageTo()).isEqualTo(196);
        assertThat(e.get(2).name()).isEqualTo("마무리");
        assertThat(e.get(2).pageFrom()).isEqualTo(172);
        assertThat(e.get(2).pageTo()).isEqualTo(174);
        assertThat(e.get(1).text()).isEqualTo("27개");
    }

    @Test
    void 붙은_번호는_글자_층이_띄어_쓴_것을_보고_나누고_못_보면_확인_필요로_남긴다() {
        Page p = new Page().text("P. 206").text("01 ㄱ, ㄷ").text("0220").layer("02 20").text("03 21개").text("04110°");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));

        assertThat(e).extracting(AnswerEntry::number).containsExactly(1, 2, 3, 4);
        assertThat(e.get(1).text()).isEqualTo("20");
        assertThat(e.get(1).issues()).isEmpty();
        assertThat(e.get(3).text()).isEqualTo("110°");
        assertThat(e.get(3).issues()).singleElement().asString().contains("경계를 추정함");
    }

    @Test
    void 문제_표시와_붙은_번호와_수식_안으로_들어간_번호를_나눈다() {
        Page p = new Page().text("동위각 168~171쪽").text("문제 4 \\(l / / n\\)").text("문제 59 cm").layer("문제 5 9 cm")
                .text("\\(6 \\angle x=30^{\\circ}\\)").layer("6 ∠x=30°");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));

        assertThat(e).extracting(AnswerEntry::number).containsExactly(4, 5, 6);
        assertThat(e.get(0).labeled()).isTrue();
        assertThat(e.get(1).text()).isEqualTo("9 cm");
        assertThat(e.get(2).text()).isEqualTo("\\(\\angle x=30^{\\circ}\\)");
    }

    @Test
    void 같은_머리에서_번호가_다시_시작하면_다른_묶음이고_문제_답이_든_긴_묶음과_짝짓는다() {
        Page p = new Page().text("중단원 점검 204쪽").text("1 X").text("2 O")
                .text("1 \\(\\angle x=50^{\\circ}\\)").text("2 54개").text("3 40°");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));
        assertThat(e).extracting(AnswerEntry::series).containsExactly(0, 0, 1, 1, 1);

        List<AnswerMatcher.Match> m = AnswerMatcher.match(
                List.of(problem("기초 문제", 1, 204), problem("기초 문제", 2, 204), problem("기본 문제", 3, 205)), e);
        assertThat(m).extracting(x -> x.finalAnswer().answer()).containsExactly("\\(\\angle x=50^{\\circ}\\)", "54개", "40°");
    }

    @Test
    void 쪽_범위가_적힌_머리를_한_쪽만_적힌_활동_머리보다_앞세운다() {
        Page p = new Page().text("활동 189쪽").text("1 (a) 360°").text("문제 / 연습 190쪽~196쪽").text("01 \\(\\angle \\mathrm{B}\\)");
        List<AnswerMatcher.Match> m = AnswerMatcher.match(List.of(problem("문제", 1, 190)),
                AnswerKeyParser.parse(List.of(p.input(1))));
        assertThat(m.getFirst().quick().name()).isEqualTo("문제 / 연습");
    }

    @Test
    void 구역_이름과_쪽_참조가_같은_높이의_두_줄이면_한_머리로_읽고_앞_답에_붙이지_않는다() {
        Page p = new Page().text("연습 190쪽~196쪽").text("05 원뿔").text("연습 기르기").beside("", "226쪽").text("1 12 cm");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));
        assertThat(e).extracting(AnswerEntry::text).containsExactly("원뿔", "12 cm");
        assertThat(e.get(1).name()).isEqualTo("연습 기르기");
        assertThat(e.get(1).pageFrom()).isEqualTo(226);
    }

    @Test
    void 빠른_정답_칸의_옆칸이_다음_번호면_따로_읽는다() {
        Page p = new Page().text("연습 186~189쪽").text("4 65°").layer("4 65° 5 25°")
                .beside("continues_line_space", "5 25°").layer("5 25°");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));
        assertThat(e).extracting(AnswerEntry::number).containsExactly(4, 5);
        assertThat(e).extracting(AnswerEntry::text).containsExactly("65°", "25°");
    }

    @Test
    void 쪽_범위가_겹치는_두_머리에서는_뒤에_시작한_머리의_답을_고른다() {
        Page p = new Page().text("1. 앞 단원 276쪽").text("1 10").text("2 20").text("3 30")
                .text("2. 다음 단원 277쪽").text("1 40").text("2 50");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));
        ExtractedProblem first = new ExtractedProblem("1. 앞 단원", "익힘책", 3, "3", 1, 276, "본문",
                new Markers(MarkerKind.NONE, 0, false), null, false, null, List.of(), List.of(1), 1, List.of());
        ExtractedProblem second = new ExtractedProblem("2. 다음 단원", "익힘책", 2, "2", 2, 277, "본문",
                new Markers(MarkerKind.NONE, 0, false), null, false, null, List.of(), List.of(2), 1, List.of());
        List<AnswerMatcher.Match> m = AnswerMatcher.match(List.of(first, second), e);
        assertThat(m).extracting(x -> x.finalAnswer().answer()).containsExactly("30", "50");
    }

    @Test
    void 목록_사이에_낀_한_쪽_상자_뒤에_바깥_번호가_이어지면_바깥_머리로_돌아간다() {
        Page p = new Page().text("연습 198쪽~203쪽").text("01 12 cm").text("상자 198쪽").text("설명 글").text("02")
                .text("(1) 5").text("03 120°");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));
        assertThat(e).extracting(AnswerEntry::label).containsExactly("01", "02", "03");
        assertThat(e).extracting(AnswerEntry::pageTo).containsOnly(203);
    }

    @Test
    void 한_쪽만_적힌_머리는_다음_머리_앞_쪽까지_덮는다() {
        Page p = new Page().text("소단원 P. 200").text("1 10").text("다음 소단원 P. 206").text("1 20");
        List<AnswerEntry> e = AnswerKeyParser.parse(List.of(p.input(1)));
        assertThat(e.get(0).pageTo()).isEqualTo(205);
        assertThat(e.get(1).pageTo()).isEqualTo(209);
    }

    @Test
    void 인쇄_쪽을_모르거나_답이_없으면_확인_필요로_남긴다() {
        List<AnswerMatcher.Match> m = AnswerMatcher.match(
                List.of(problem("평가", 1, 300), new ExtractedProblem(null, "평가", 2, "2", 1, null, "본문",
                        new Markers(MarkerKind.NONE, 0, false), null, false, null, List.of(), List.of(1), 1, List.of())),
                List.of());
        assertThat(m.get(0).issues()).containsExactly("정답을 못 찾음");
        assertThat(m.get(1).issues()).containsExactly("인쇄 쪽 번호를 몰라 정답을 찾을 수 없음");
    }

    static ExtractedProblem problem(int number, int printedPage, MarkerKind kind, int subs) {
        return new ExtractedProblem("단원", "단원 마무리", number, String.format("%02d", number), 1, printedPage, "본문",
                new Markers(kind, subs, false), null, false, null, List.of(), List.of(1), 1.0, List.of());
    }

    /** 빠른 정답 목록 뒤에 서술형 풀이와 채점 기준 표, 그 옆 채점 단계 표시가 나오는 정답지 */
    static List<AnswerEntry> quickThenExplanations() {
        Page p = new Page();
        p.add("text", "", "단원 마무리 P. 100", 28);
        for (int n = 1; n <= 8; n++) {
            p.add("text", "continues_line_newline", String.format("%02d", n) + " " + (n * 10) + "개", 28);
        }
        p.text("03 따라서 최소한 \\(20+10=30\\) (개)가 필요하다.");
        p.add("equation_number", "", "3", 28);
        p.add("table", "", "\\begin{tabular}{|l|l|} 채점 기준 & 배점 비율 \\\\ 삼번 기준 & 100 \\% \\end{tabular}", 28);
        p.text("06 따라서 합은 \\(60\\) 개이다.");
        p.add("equation_number", "", "3", 28);
        p.add("equation_number", "", "4", 28);
        p.add("table", "", "\\begin{tabular}{|l|l|} 채점 기준 & 배점 비율 \\\\ 육번 기준 & 100 \\% \\end{tabular}", 28);
        return AnswerKeyParser.parse(List.of(p.input(1)));
    }

    @Test
    void 풀이_옆_채점_단계_표시는_번호로_읽지_않고_채점_기준은_그_문제에_붙는다() {
        List<AnswerEntry> entries = quickThenExplanations();
        assertThat(entries).noneMatch(e -> e.text().isBlank());
        AnswerEntry six = entries.stream().filter(e -> e.number() == 6 && !e.quick()).findFirst().orElseThrow();
        assertThat(six.rubric()).contains("육번 기준");
    }

    @Test
    void 채점_단계_표시와_같은_번호의_빠른_정답을_잃지_않는다() {
        List<AnswerMatcher.Match> m = AnswerMatcher.match(List.of(problem(4, 100, MarkerKind.NONE, 0), problem(8, 100, MarkerKind.NONE, 0)), quickThenExplanations());
        assertThat(m.getFirst().finalAnswer().answer()).isEqualTo("40개");
    }

    @Test
    void 빠른_정답_문제에_뒤_묶음의_풀이와_채점_기준을_함께_붙인다() {
        AnswerMatcher.Match m = AnswerMatcher.match(List.of(problem(3, 100, MarkerKind.NONE, 0), problem(8, 100, MarkerKind.NONE, 0)), quickThenExplanations()).getFirst();
        assertThat(m.finalAnswer().answer()).isEqualTo("30개");
        assertThat(m.explanation().rubric()).contains("삼번 기준");
    }

    @Test
    void 답이_맞물리지_않는_다른_묶음의_풀이는_붙이지_않는다() {
        assertThat(AnswerMatcher.agrees("30개", "최소한 20+10=30 (개)")).isTrue();
        assertThat(AnswerMatcher.agrees("31개", "최소한 20+10=30 (개)")).isFalse();
        assertThat(AnswerMatcher.agrees("정십각형", "따라서 정십각형이다")).isTrue();
        assertThat(AnswerMatcher.agrees("정구각형", "따라서 정십각형이다")).isFalse();
    }

    @Test
    void 소문항이_여럿인데_풀이_끝의_값_하나면_답으로_쓰지_않는다() {
        Page p = new Page();
        p.add("text", "", "단원 P. 100", 28);
        p.text("1 (1) 평행하므로 각은 같다.");
        p.add("math", "", "\\[\\angle a=180^{\\circ}-60^{\\circ}=120^{\\circ}\\]", 28);
        List<AnswerEntry> entries = AnswerKeyParser.parse(List.of(p.input(1)));
        assertThat(AnswerMatcher.match(List.of(problem(1, 100, MarkerKind.SUBQUESTIONS, 3)), entries).getFirst().finalAnswer().answer()).isNull();
        assertThat(AnswerMatcher.match(List.of(problem(1, 100, MarkerKind.NONE, 0)), entries).getFirst().finalAnswer().answer()).isNotNull();
    }
}
