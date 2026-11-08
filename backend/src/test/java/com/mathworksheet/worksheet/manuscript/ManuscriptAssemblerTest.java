package com.mathworksheet.worksheet.manuscript;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.ChoiceSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.FigureSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.GroupSnapshot;
import com.mathworksheet.worksheet.domain.SpaceSize;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Item;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Layout;

class ManuscriptAssemblerTest {

    final ManuscriptAssembler assembler = new ManuscriptAssembler();
    final Layout layout = new Layout(type -> switch (type) {
        case CHOICE -> new BigDecimal("1.0");
        case SHORT -> new BigDecimal("3.0");
        case ESSAY -> new BigDecimal("8.0");
    }, new BigDecimal("8.2"));

    @Test
    void 담은_순서대로_1번부터_번호를_매긴다() {
        String md = assembler.assemble(List.of(
                item(shortProblem(10L, "첫 문제", "1"), SpaceSize.NORMAL),
                item(shortProblem(20L, "둘째 문제", "2"), SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("::: {.problem num=\"1\" type=\"short\" space=\"3cm\"}\n첫 문제")
                .contains("::: {.problem num=\"2\" type=\"short\" space=\"3cm\"}\n둘째 문제");
    }

    @Test
    void 풀이_공간은_형식_기본값에_크기를_곱한다() {
        String md = assembler.assemble(List.of(
                item(shortProblem(1L, "a", "1"), SpaceSize.SMALL),
                item(shortProblem(2L, "b", "1"), SpaceSize.LARGE)), layout).markdown();

        assertThat(md).contains("num=\"1\" type=\"short\" space=\"1.5cm\"").contains("num=\"2\" type=\"short\" space=\"6cm\"");
    }

    @Test
    void 보기와_정답을_구역으로_붙인다() {
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.CHOICE, "최솟값은?",
                List.of(new ChoiceSnapshot(1, "\\(-4\\)", false), new ChoiceSnapshot(2, "\\(-3\\)", false)),
                "②", AnswerStatus.ENTERED, "교재 1쪽", List.of(), null);

        String md = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).isEqualTo("""
                ::: {.problem num="1" type="choice" space="1cm"}
                최솟값은?

                ::: choices
                ① \\(-4\\)
                ② \\(-3\\)
                :::

                ::: answer
                ②
                :::
                :::
                """);
    }

    @Test
    void 정답이_그림인_문제는_글_정답이_없을_때만_답지_안내를_넣는다() {
        ProblemSnapshot figure = new ProblemSnapshot(1L, 0, ProblemType.SHORT, "그림 위에 나타내시오.", List.of(), null,
                AnswerStatus.LATER, "출판사 A 199쪽 2번", List.of(), null, null, null, null, false, null, "그림으로 답하는 문제: 정답지 해설 참고");
        ProblemSnapshot typed = new ProblemSnapshot(2L, 0, ProblemType.SHORT, "그림 위에 나타내시오.", List.of(), "(1) 부채꼴 AOC",
                AnswerStatus.ENTERED, "출판사 A 199쪽 2번", List.of(), null, null, null, null, false, null, "그림으로 답하는 문제: 정답지 해설 참고");

        assertThat(assembler.assemble(List.of(item(figure, SpaceSize.NORMAL)), layout).markdown())
                .contains("answer-note=\"그림으로 답하는 문제: 정답지 해설 참고\"");
        assertThat(assembler.assemble(List.of(item(typed, SpaceSize.NORMAL)), layout).markdown())
                .doesNotContain("answer-note=").contains("::: answer").contains("부채꼴 AOC");
    }

    @Test
    void 정답이_없을_때만_출처를_넣는다() {
        ProblemSnapshot noAnswer = new ProblemSnapshot(1L, 0, ProblemType.SHORT, "본문", List.of(), null,
                AnswerStatus.LATER, "○○문제집 \"중2\" 52쪽 1203번", List.of(), null);

        String md = assembler.assemble(List.of(item(noAnswer, SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("source=\"○○문제집 \\\"중2\\\" 52쪽 1203번\"").doesNotContain("::: answer");
        assertThat(assembler.assemble(List.of(item(shortProblem(2L, "본문", "4"), SpaceSize.NORMAL)), layout).markdown())
                .doesNotContain("source=");
    }

    @Test
    void 이어진_묶음_문제는_공통_지문을_한_번만_넣고_범위를_매긴다() {
        GroupSnapshot g = new GroupSnapshot(7L, 0, "공통 지문", List.of());
        String md = assembler.assemble(List.of(
                item(shortProblem(1L, "앞 문제", "1"), SpaceSize.NORMAL),
                item(grouped(2L, "하위 1", g), SpaceSize.NORMAL),
                item(grouped(3L, "하위 2", g), SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("::: {.group range=\"2~3\"}\n공통 지문\n\n::: {.problem num=\"2\"");
        assertThat(md.indexOf("공통 지문")).isEqualTo(md.lastIndexOf("공통 지문"));
        assertThat(md).endsWith("하위 2\n\n::: answer\n1\n:::\n:::\n:::\n");
    }

    @Test
    void 그림_표시를_단_너비_기준_cm_크기의_그림으로_바꾼다() {
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.SHORT, "그림을 보고\n\n[그림:p12_1]", List.of(), "1",
                AnswerStatus.ENTERED, "", List.of(new FigureSnapshot("p12_1", "figures/12/12_1.png", 30)), null);

        var manuscript = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout);

        assertThat(manuscript.markdown()).contains("![](images/p12_1.png){width=2.5cm}");
        assertThat(manuscript.figureFiles()).containsEntry("images/p12_1.png", "figures/12/12_1.png");
        assertThat(manuscript.unknownMarkers()).isEmpty();
    }

    @Test
    void 보기가_모두_그림형이면_번호_줄_없이_그림형_보기_구역에_그림만_넣는다() {
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.CHOICE, "그래프로 알맞은 것은?",
                List.of(new ChoiceSnapshot(1, "[그림:p30_2]", true), new ChoiceSnapshot(2, "", true),
                        new ChoiceSnapshot(3, "", true), new ChoiceSnapshot(4, "", true), new ChoiceSnapshot(5, "", true)),
                "③", AnswerStatus.ENTERED, "", List.of(new FigureSnapshot("p30_2", "figures/30/30_2.png", 80)), null);

        var manuscript = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout);

        assertThat(manuscript.markdown()).isEqualTo("""
                ::: {.problem num="1" type="choice" space="1cm"}
                그래프로 알맞은 것은?

                ::: {.choices .image}
                ![](images/p30_2.png){width=6.6cm}
                :::

                ::: answer
                ③
                :::
                :::
                """);
        assertThat(manuscript.figureFiles()).containsEntry("images/p30_2.png", "figures/30/30_2.png");
        assertThat(manuscript.unknownMarkers()).isEmpty();
    }

    @Test
    void 그림형이_아닌_보기가_하나라도_있으면_평소처럼_번호_줄을_만든다() {
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.CHOICE, "고르시오.",
                List.of(new ChoiceSnapshot(1, "가", true), new ChoiceSnapshot(2, "나", false)),
                "①", AnswerStatus.ENTERED, "", List.of(), null);

        String md = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("::: choices\n① 가\n② 나\n:::").doesNotContain(".image");
    }

    @Test
    void 그림형_보기의_그림_정보가_없으면_표시를_그대로_두고_누락으로_알린다() {
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.CHOICE, "고르시오.",
                List.of(new ChoiceSnapshot(1, "[그림:없는보기]", true), new ChoiceSnapshot(2, "", true)),
                "①", AnswerStatus.ENTERED, "", List.of(), null);

        var manuscript = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout);

        assertThat(manuscript.markdown()).contains("::: {.choices .image}\n[그림:없는보기]\n:::");
        assertThat(manuscript.unknownMarkers()).containsExactly("없는보기");
    }

    @Test
    void 그림_정보가_없는_표시는_그대로_두고_누락으로_알린다() {
        var manuscript = assembler.assemble(List.of(item(shortProblem(1L, "[그림:없는그림]", "1"), SpaceSize.NORMAL)), layout);

        assertThat(manuscript.markdown()).contains("[그림:없는그림]");
        assertThat(manuscript.unknownMarkers()).containsExactly("없는그림");
    }

    @Test
    void 본문_보기_공통_지문의_줄_맨_앞_번호_표시는_번호_목록이_되지_않게_이스케이프한다() {
        GroupSnapshot g = new GroupSnapshot(9L, 0, "(가) 다음 표를 보고 답하시오.\n\n(1) 첫 조건", List.of());
        ProblemSnapshot choice = new ProblemSnapshot(1L, 0, ProblemType.CHOICE, "다음 물음에 답하시오.\n\n(1) 옳은 것은?",
                List.of(new ChoiceSnapshot(1, "(1) 만", false), new ChoiceSnapshot(2, "\\(x\\)", false)),
                "①", AnswerStatus.ENTERED, "", List.of(), null);

        String md = assembler.assemble(List.of(item(choice, SpaceSize.NORMAL),
                item(grouped(2L, "1. 값을 구하시오.", g), SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("다음 물음에 답하시오.\n\n(1\\) 옳은 것은?")
                .contains("① (1\\) 만")
                .contains("(가) 다음 표를 보고 답하시오.\n\n(1\\) 첫 조건")   // "(가)"는 Pandoc 번호 표시가 아니다
                .contains("1\\. 값을 구하시오.");
    }

    @Test
    void 수식_표시_없이_LaTeX만_저장된_정답_줄은_원고에서만_수식으로_감싼다() {
        assertThat(ManuscriptAssembler.answerMath("72^{\\circ}")).isEqualTo("\\(72^{\\circ}\\)");
        assertThat(ManuscriptAssembler.answerMath("\\angle x=36^{\\circ}")).isEqualTo("\\(\\angle x=36^{\\circ}\\)");
        assertThat(ManuscriptAssembler.answerMath("20 \\text { (개) }")).isEqualTo("\\(20 \\text { (개) }\\)");
        // 하위 문항 번호는 수식 밖에 두고 줄마다 따로 판단한다
        assertThat(ManuscriptAssembler.answerMath("(1) 72^{\\circ}\n(2) 35개\n(3) \\(x=2\\)"))
                .isEqualTo("(1) \\(72^{\\circ}\\)\n(2) 35개\n(3) \\(x=2\\)");
        // 이미 수식 표시가 있거나 LaTeX 기호가 없으면 그대로
        assertThat(ManuscriptAssembler.answerMath("\\(x=3\\)")).isEqualTo("\\(x=3\\)");
        assertThat(ManuscriptAssembler.answerMath("②")).isEqualTo("②");
        assertThat(ManuscriptAssembler.answerMath("27개")).isEqualTo("27개");
    }

    @Test
    void 감싼_정답도_번호_이스케이프와_함께_원고에_들어가고_저장된_정답은_그대로다() {
        ProblemSnapshot p = shortProblem(1L, "각의 크기를 구하시오.", "(1) 72^{\\circ}\n(2) 1179\\left(\\mathrm{~cm}^{3}\\right)");

        String md = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("::: answer\n(1\\) \\(72^{\\circ}\\)\n(2\\) \\(1179\\left(\\mathrm{~cm}^{3}\\right)\\)\n:::");
        assertThat(p.answer()).isEqualTo("(1) 72^{\\circ}\n(2) 1179\\left(\\mathrm{~cm}^{3}\\right)");
    }

    @Test
    void 번호_표시가_아닌_괄호와_수식은_그대로_둔다() {
        String body = "(1)에서 구한 값을 쓰시오.\n\\(f(1)\\)의 값\n\\[\n(1)\n\\]";

        assertThat(assembler.assemble(List.of(item(shortProblem(1L, body, "1"), SpaceSize.NORMAL)), layout).markdown())
                .contains(body);
    }

    @Test
    void 본문의_줄은_원고에_그대로_남고_저장된_본문도_그대로다() {
        // 줄을 Word에서 나눌지는 Lua 필터가 정한다. 원고는 줄 끝에 아무것도 붙이지 않는다(기준 원고와 글자 단위로 같아야 한다)
        String body = "다음 자료를 보시오.\n(단위: 회)\n34 21\n25 30\n(1) 계급의 개수\n[그림:f1]\n(2) 계급의 크기";
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.SHORT, body, List.of(), "1", AnswerStatus.ENTERED, "",
                List.of(new FigureSnapshot("f1", "images/f1.png", 50)), null);

        String md = assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout).markdown();

        assertThat(md).contains("다음 자료를 보시오.\n(단위: 회)\n34 21\n25 30\n(1\\) 계급의 개수\n"
                + "![](images/f1.png){width=4.1cm}\n(2\\) 계급의 크기\n");
        assertThat(p.bodyMarkdown()).isEqualTo(body);
    }

    private static Item item(ProblemSnapshot p, SpaceSize space) {
        return new Item(p, space);
    }

    private static ProblemSnapshot shortProblem(Long id, String body, String answer) {
        return new ProblemSnapshot(id, 0, ProblemType.SHORT, body, List.of(), answer,
                answer == null ? AnswerStatus.LATER : AnswerStatus.ENTERED, "", List.of(), null);
    }

    private static ProblemSnapshot grouped(Long id, String body, GroupSnapshot g) {
        return new ProblemSnapshot(id, 0, ProblemType.SHORT, body, List.of(), "1", AnswerStatus.ENTERED, "", List.of(), g);
    }

    @org.junit.jupiter.api.Nested
    class 오른쪽_그림 {

        private String manuscript(String body, FigureSnapshot... figures) {
            ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.SHORT, body, List.of(), "4", AnswerStatus.ENTERED, "출처", List.of(figures), null);
            return assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), new ManuscriptAssembler.Layout(t -> java.math.BigDecimal.ONE, new java.math.BigDecimal("8.2"))).markdown();
        }

        @Test
        void 본문에_오른쪽이_있고_그림이_단_절반_이하면_오른쪽_표시를_붙인다() {
            assertThat(manuscript("오른쪽 그림에서\n[그림:a]", new FigureSnapshot("a", "figures/a.png", 30, 3.2))).contains("{width=3.2cm .side}");
        }

        @Test
        void 오른쪽이라는_말이_없으면_붙이지_않는다() {
            assertThat(manuscript("다음 그림에서\n[그림:a]", new FigureSnapshot("a", "figures/a.png", 30, 3.2))).doesNotContain(".side");
        }

        @Test
        void 그림이_단_절반보다_크면_붙이지_않는다() {
            assertThat(manuscript("오른쪽 그림에서\n[그림:a]", new FigureSnapshot("a", "figures/a.png", 50, 4.5))).doesNotContain(".side");
        }

        @Test
        void 그림이_둘이면_붙이지_않는다() {
            assertThat(manuscript("오른쪽 그림에서\n[그림:a]\n[그림:b]", new FigureSnapshot("a", "figures/a.png", 30, 3.2), new FigureSnapshot("b", "figures/b.png", 30, 3.2)))
                    .doesNotContain(".side");
        }

        @Test
        void 인쇄_너비가_없는_예전_그림은_저장된_문제지_모양을_지키려고_붙이지_않는다() {
            assertThat(manuscript("오른쪽 그림에서\n[그림:a]", new FigureSnapshot("a", "figures/a.png", 30))).doesNotContain(".side");
        }
    }

    @org.junit.jupiter.api.Nested
    class 그림_인쇄_너비 {

        private String widthOf(ProblemSnapshot.FigureSnapshot figure) {
            ManuscriptAssembler.Layout layout = new ManuscriptAssembler.Layout(t -> java.math.BigDecimal.ONE, new java.math.BigDecimal("8.2"));
            ProblemSnapshot base = new ProblemSnapshot(1L, 0, ProblemType.SHORT, "본문\n[그림:a]", List.of(), "4", AnswerStatus.ENTERED, "출처", List.of(figure), null);
            return new ManuscriptAssembler().assemble(java.util.List.of(new ManuscriptAssembler.Item(base, com.mathworksheet.worksheet.domain.SpaceSize.NORMAL)), layout).markdown();
        }

        @org.junit.jupiter.api.Test
        void 인쇄_너비가_있으면_그_크기로_넣는다() {
            org.assertj.core.api.Assertions.assertThat(widthOf(new ProblemSnapshot.FigureSnapshot("a", "figures/a.png", 30, 3.82))).contains("{width=3.8cm}");
        }

        @org.junit.jupiter.api.Test
        void 단_너비의_80퍼센트를_넘지_않는다() {
            org.assertj.core.api.Assertions.assertThat(widthOf(new ProblemSnapshot.FigureSnapshot("a", "figures/a.png", 80, 7.72))).contains("{width=6.6cm}");
        }

        @org.junit.jupiter.api.Test
        void 인쇄_너비가_없는_예전_그림은_단_너비_비율을_쓴다() {
            org.assertj.core.api.Assertions.assertThat(widthOf(new ProblemSnapshot.FigureSnapshot("a", "figures/a.png", 50))).contains("{width=4.1cm}");
        }
    }

    @org.junit.jupiter.api.Nested
    class 보기_상자 {

        @Test
        void 보기_줄과_항목을_상자_구역으로_감싼다() {
            assertThat(ManuscriptAssembler.bogiBox("옳은 것을 고르시오.\n보기\nㄱ. 가\nㄴ. 나")).isEqualTo("옳은 것을 고르시오.\n\n::: bogi\nㄱ. 가\nㄴ. 나\n:::");
        }

        @Test
        void 상자_뒤의_그림은_상자_밖에_둔다() {
            assertThat(ManuscriptAssembler.bogiBox("고르시오.\n<보기>\nᄀ. 가\nㄴ. 나\n[그림:a]")).isEqualTo("고르시오.\n\n::: bogi\nᄀ. 가\nㄴ. 나\n:::\n\n[그림:a]");
        }

        @Test
        void 항목이_하나뿐이거나_보기_줄이_없으면_그대로_둔다() {
            assertThat(ManuscriptAssembler.bogiBox("보기\nㄱ. 가\n이어지는 글")).isEqualTo("보기\nㄱ. 가\n이어지는 글");
            assertThat(ManuscriptAssembler.bogiBox("ㄱ. 가\nㄴ. 나")).isEqualTo("ㄱ. 가\nㄴ. 나");
        }

        @Test
        void 이미_구역이_있으면_건드리지_않는다() {
            String body = "::: bogi\nㄱ. 가\n:::\n보기\nㄱ. 가\nㄴ. 나";
            assertThat(ManuscriptAssembler.bogiBox(body)).isEqualTo(body);
        }
    }

    @Test
    void 표시_보정이_있으면_원고에_그_글자를_쓰고_저장_본문은_그대로_스냅샷에_남는다() {
        ProblemSnapshot p = new ProblemSnapshot(1L, 0, ProblemType.SHORT, "각의 크 기", List.of(), "4", AnswerStatus.ENTERED, "출처", List.of(), null,
                null, null, null, false, "각의 크기");
        assertThat(assembler.assemble(List.of(item(p, SpaceSize.NORMAL)), layout).markdown()).contains("각의 크기").doesNotContain("크 기");
        assertThat(p.bodyMarkdown()).isEqualTo("각의 크 기");
    }
}
