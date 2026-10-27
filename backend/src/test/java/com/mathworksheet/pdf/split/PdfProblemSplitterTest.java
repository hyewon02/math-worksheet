package com.mathworksheet.pdf.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.PdfProblemSplitter.PageInput;

/** 가짜 Mathpix 줄 데이터로 나누기 규칙을 확인한다(출판사 글은 쓰지 않는다) */
class PdfProblemSplitterTest {

    /** 줄을 차례로 쌓는 도우미. y는 줄마다 60px씩 내려간다 */
    static final class Page {
        final int number;
        final List<Line> lines = new ArrayList<>();
        final List<TextLine> textLayer = new ArrayList<>();
        int y = 300;
        int id;

        Page(int number) {
            this.number = number;
        }

        Page add(String type, String subtype, String text, int x, Integer column, Integer font, String parent) {
            lines.add(new Line("l" + (++id), parent, type, subtype, text, new Region(x, y, 600, 45), column, font, 1.0));
            y += 60;
            return this;
        }

        Page text(String t) {
            return add("text", "", t, 200, 1, 28, null);
        }

        Page cont(String t) {
            return add("text", "continues_line_space", t, 200, 1, 28, null);
        }

        Page header(String t) {
            return add("section_header", "", t, 200, 0, 50, null);
        }

        Page number(String n) {
            return add("text", "", n, 200, 1, 56, null);
        }

        Page diagram() {
            return add("diagram", "", "", 900, 1, 28, null);
        }

        /** 같은 높이에 하나 더(번호 옆 표시·난이도 점) */
        Page sameRow(String type, String t, int x) {
            y -= 60;
            return add(type, "continues_line_space", t, x, 1, 28, null);
        }

        /** 이 줄 자리의 글자 층(①인지 ⑴인지) */
        Page layer(String t) {
            Line last = lines.getLast();
            double s = 600.0 / 2000;
            textLayer.add(new TextLine(t, last.region().x() * s, last.region().y() * s, 100, 12));
            return this;
        }

        PageInput input() {
            return new PageInput(new MathpixPage(number, 2000, 2600, List.copyOf(lines)),
                    new PageText(number, 600, 780, List.copyOf(textLayer)), 100 + number);
        }
    }

    static List<ExtractedProblem> split(Page... pages) {
        return new PdfProblemSplitter(SectionRules.defaults()).split(java.util.Arrays.stream(pages).map(Page::input).toList())
                .problems();
    }

    @Test
    void 본문의_문제_N은_그_문단과_하위_문항까지만이고_뒤의_설명은_붙지_않는다() {
        Page p = new Page(1).header("Lesson title").text("문제 3 다음을 구하시오.").cont("(이어지는 줄)")
                .text("(1) first").text("(2) second").text("Explanation paragraph that follows.")
                .text("문제 4 Another one?");
        List<ExtractedProblem> r = split(p);

        assertThat(r).extracting(ExtractedProblem::label).containsExactly("문제 3", "문제 4");
        assertThat(r.get(0).body()).isEqualTo("다음을 구하시오. (이어지는 줄)\n(1) first\n(2) second");
        assertThat(r.get(0).section()).isEqualTo("문제");
        assertThat(r.get(0).lesson()).isEqualTo("Lesson title");
        assertThat(r.get(0).printedPage()).isEqualTo(101);
    }

    @Test
    void 문제_표시와_번호가_따로_있으면_다음_문단이_본문이다() {
        Page p = new Page(1).text("문제").cont("01").text("오른쪽 그림을 보고 답하시오.").text("Next explanation.");
        List<ExtractedProblem> r = split(p);
        assertThat(r).singleElement().satisfies(x -> {
            assertThat(x.number()).isEqualTo(1);
            assertThat(x.body()).isEqualTo("오른쪽 그림을 보고 답하시오.");
        });
    }

    @Test
    void 연습_구역의_번호_문제는_다음_번호까지이고_활동_구역은_뺀다() {
        Page p = new Page(1).header("개념 열기").text("1 활동으로 해 보시오.")
                .header("중단원 마무리").text("1 다음을 구하시오.").text("second paragraph of 1")
                .text("2 다음 값을 구하시오.");
        List<ExtractedProblem> r = split(p);
        assertThat(r).extracting(ExtractedProblem::number).containsExactly(1, 2);
        assertThat(r.get(0).body()).isEqualTo("다음을 구하시오.\nsecond paragraph of 1");
        assertThat(r.get(0).section()).isEqualTo("중단원 마무리");
    }

    @Test
    void 선생님이_구역_표에서_고른_값이_기본_규칙보다_앞선다() {
        Page p = new Page(1).header("Special Drill").text("1 다음을 구하시오.");
        assertThat(split(p)).isEmpty();
        List<ExtractedProblem> chosen = new PdfProblemSplitter(new SectionRules(java.util.Map.of("Special Drill", true)))
                .split(List.of(p.input())).problems();
        assertThat(chosen).hasSize(1);
    }

    @Test
    void 쪽_위의_page_info도_구역_이름이면_구역_머리로_쓰고_꼬리말은_뺀다() {
        Page p = new Page(1);
        p.y = 100;
        p.add("page_info", "", "중단원 마무리", 200, 0, 60, null);
        p.y = 300;
        p.text("1 다음을 구하시오.");
        p.y = 2500;
        p.add("page_info", "", "101", 100, 0, 20, null);
        List<ExtractedProblem> r = split(p);
        assertThat(r).singleElement().satisfies(x -> assertThat(x.body()).isEqualTo("다음을 구하시오."));
    }

    @Test
    void 번호만_있는_줄_옆의_표시는_본문에서_빼고_서술형_표시는_서술형으로_쓴다() {
        Page p = new Page(1).header("단원 마무리").number("01").sameRow("text", "서술형", 300).sameRow("text", "●●○○○", 900)
                .text("다음을 구하시오.");
        List<ExtractedProblem> r = split(p);
        assertThat(r).singleElement().satisfies(x -> {
            assertThat(x.body()).isEqualTo("다음을 구하시오.");
            assertThat(x.essay()).isTrue();
            assertThat(x.difficulty()).isEqualTo("●●○○○");
        });
    }

    @Test
    void 범위_머리가_풀이_과정을_쓰라는_말이면_서술형이고_아니면_공통_지문_묶음이다() {
        Page p = new Page(1).header("대단원 평가").text("[2~3] 다음 문제의 풀이 과정을 자세히 쓰시오.")
                .text("2 다음을 구하시오.").text("3 다음을 구하시오.")
                .text("[4~5] 다음 그림을 보고 물음에 답하시오.").text("4 다음 값을 구하시오.");
        List<ExtractedProblem> r = split(p);
        assertThat(r).extracting(ExtractedProblem::essay).containsExactly(true, true, false);
        assertThat(r.get(2).group()).isEqualTo("4~5");
    }

    @Test
    void 보기와_하위_문항은_같은_자리_글자_층의_기호로_가른다() {
        Page choices = new Page(1).header("평가").text("1 옳지 않은 것은?")
                .text("(1) a").layer("① a").text("(2) b").layer("② b").text("(3) c").text("(4) d").text("(5) e");
        Page subs = new Page(2).header("평가").text("1 다음을 구하시오.").text("(1) a").layer("⑴ a").text("(2) b").layer("⑵ b");
        assertThat(split(choices).getFirst().markers().kind()).isEqualTo(MarkerKind.CHOICES);
        assertThat(split(subs).getFirst().markers().kind()).isEqualTo(MarkerKind.SUBQUESTIONS);
        assertThat(split(subs).getFirst().markers().guessed()).isFalse();
    }

    @Test
    void 그림_표시는_문장_한가운데가_아니라_문단_뒤에_넣고_쪽마다_이름이_다르다() {
        Page p = new Page(7).header("평가").text("1 오른쪽 그림에서 x의").diagram().cont("값을 구하시오.")
                .text("2 다음 그림을 보시오.").diagram();
        List<ExtractedProblem> r = split(p);
        assertThat(r.get(0).body()).isEqualTo("오른쪽 그림에서 x의 값을 구하시오.\n[그림:p7_1]");
        assertThat(r.get(1).body()).isEqualTo("다음 그림을 보시오.\n[그림:p7_2]");
    }

    @Test
    void 읽기_순서가_섞여도_번호순으로_놓고_빠진_번호만_확인_필요로_남긴다() {
        Page p = new Page(1).header("평가").text("1 다음을 구하시오.").text("3 다음을 구하시오.").text("2 다음을 구하시오.")
                .text("5 다음을 구하시오.");
        List<ExtractedProblem> r = split(p);
        assertThat(r).extracting(ExtractedProblem::number).containsExactly(1, 2, 3, 5);
        assertThat(r.get(3).issues()).containsExactly("앞 번호가 빠짐(3 다음 5)");
        assertThat(r.get(0).issues()).isEmpty();
    }

    @Test
    void 짧고_묻는_말이_없는_번호_줄은_요약의_소제목으로_본다() {
        Page p = new Page(1).header("마무리").text("3 동위각과 엇각").text("1 다음을 구하시오.");
        assertThat(split(p)).extracting(ExtractedProblem::number).containsExactly(1);
    }

    @Test
    void 단원_제목이_있는_쪽은_번호가_1부터_다시_시작해도_같은_연습_구역이다() {
        Page p1 = new Page(1).header("수학 익힘책").header("1. 앞 단원").text("1 다음을 구하시오.").text("2 다음 값을 구하시오.");
        Page p2 = new Page(2).header("2. 다음 단원").text("1 다음을 구하시오.");
        List<ExtractedProblem> r = split(p1, p2);
        assertThat(r).extracting(ExtractedProblem::number).containsExactly(1, 2, 1);
        assertThat(r.get(2).section()).isEqualTo("수학 익힘책");
        assertThat(r.get(2).lesson()).isEqualTo("2. 다음 단원");
        assertThat(r.get(2).issues()).isEmpty();
    }

    @Test
    void 여백의_문제_표시와_같은_높이면_이어지는_줄도_그_문제의_시작이다() {
        Page p = new Page(1).add("text", "", "문제 02", 100, 1, 28, null)
                .sameRow("text", "다음 다각형의 대각선의 개수를 구하시오.", 400);
        List<ExtractedProblem> r = split(p);
        assertThat(r).singleElement().satisfies(x -> {
            assertThat(x.number()).isEqualTo(2);
            assertThat(x.body()).isEqualTo("다음 다각형의 대각선의 개수를 구하시오.");
        });
    }

    @Test
    void 본문은_줄_글자를_이어_붙이기만_한다() {
        Page p = new Page(1).header("평가").text("1 값은 \\(\\frac{1}{2}\\) 이다.  이 값을 구하시오.");
        assertThat(split(p).getFirst().body()).isEqualTo("값은 \\(\\frac{1}{2}\\) 이다.  이 값을 구하시오.");
    }
}
