package com.mathworksheet.problem.quality;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.inspect.PageText;
import com.mathworksheet.pdf.inspect.TextLine;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.PdfProblemSplitter;

/** 가짜 줄 데이터로 □ 자리와 낱말 중간 공백을 확인한다(글자 층과 Mathpix 좌표 배율 1) */
class DisplayEditsTest {

    private final List<Line> lines = new ArrayList<>();
    private final List<TextLine> layer = new ArrayList<>();
    private int id;

    private Line line(String type, String subtype, String text, int x, int y, int w) {
        Line l = new Line("l" + (++id), null, type, subtype, text, new Region(x, y, w, 40), 1, 28, 1);
        lines.add(l);
        return l;
    }

    private List<DisplayEdits.Edit> run(String body) {
        var page = new PdfProblemSplitter.PageInput(new MathpixPage(1, 1000, 1400, List.copyOf(lines)),
                new PageText(1, 1000, 1400, List.copyOf(layer)), 1);
        return DisplayEdits.compute(body, List.of(page));
    }

    @Test
    void 글자_층_줄_끝에_공백이_없으면_낱말_중간_공백을_뺀다() {
        line("text", "", "각의 크", 100, 100, 300);
        line("text", "continues_line_space", "기를 구하시오.", 100, 150, 300);
        layer.add(new TextLine("각의 크", 100, 110, 300, 10, 10, false));
        String body = "각의 크 기를 구하시오.";
        assertThat(DisplayEdits.apply(body, run(body))).isEqualTo("각의 크기를 구하시오.");
    }

    @Test
    void 글자_층_줄_끝에_공백이_있으면_진짜_띄어쓰기라_둔다() {
        line("text", "", "한 변의", 100, 100, 300);
        line("text", "continues_line_space", "길이를 구하시오.", 100, 150, 300);
        layer.add(new TextLine("한 변의", 100, 110, 300, 10, 10, true));
        assertThat(run("한 변의 길이를 구하시오.")).isEmpty();
    }

    @Test
    void 글자_층이_없거나_다른_글자로_끝나면_근거가_없어_둔다() {
        line("text", "", "각의 크", 100, 100, 300);
        line("text", "continues_line_space", "기를 구하시오.", 100, 150, 300);
        assertThat(run("각의 크 기를 구하시오.")).isEmpty();
        layer.add(new TextLine("깨진글자", 100, 110, 300, 10, 10, false));
        assertThat(run("각의 크 기를 구하시오.")).isEmpty();
    }

    @Test
    void 수식과_맞닿은_줄바꿈은_건드리지_않는다() {
        line("text", "", "길이는 \\(x\\)", 100, 100, 300);
        line("text", "continues_line_space", "이다.", 100, 150, 300);
        layer.add(new TextLine("길이는 x", 100, 110, 300, 10, 10, false));
        assertThat(run("길이는 \\(x\\) 이다.")).isEmpty();
    }

    @Test
    void 빈칸은_같은_줄의_앞_글자_뒤에_넣고_수식_구분자_바로_뒤에는_공백을_붙이지_않는다() {
        line("text", "", "\\(180^{\\circ} \\times(\\)", 100, 100, 300);
        line("form_field", "box", "", 400, 100, 60);
        line("text", "continues_line_no_space", ")이다.", 460, 100, 100);
        String body = "안에 알맞은 수: \\(180^{\\circ} \\times(\\))이다.";
        assertThat(DisplayEdits.apply(body, run(body))).isEqualTo("안에 알맞은 수: \\(180^{\\circ} \\times(\\)□)이다.");
    }

    @Test
    void 한글_뒤_빈칸은_한_칸_띄운다() {
        line("text", "", "다음", 100, 100, 60);
        line("form_field", "box", "", 170, 100, 50);
        line("text", "continues_line_space", "안에 알맞은 것을 써넣으시오.", 225, 100, 400);
        String body = "다음 안에 알맞은 것을 써넣으시오.";
        assertThat(DisplayEdits.apply(body, run(body))).isEqualTo("다음 □ 안에 알맞은 것을 써넣으시오.");
    }

    @Test
    void 줄_맨_앞_빈칸은_뒤_글자_앞에_넣는다() {
        line("form_field", "box", "", 100, 100, 60);
        line("text", "", "이다.", 165, 100, 80);
        String body = "안에 알맞은 수: \\(n\\)의 값은 이다.";
        assertThat(DisplayEdits.apply(body, run(body))).isEqualTo("안에 알맞은 수: \\(n\\)의 값은 □이다.");
    }

    @Test
    void 옆_글자가_본문에_여러_번_나오면_자리를_몰라_넣지_않는다() {
        line("text", "", "이다", 100, 100, 60);
        line("form_field", "box", "", 170, 100, 50);
        assertThat(run("안에 알맞은 말: 이다 그리고 이다")).isEmpty();
    }

    @Test
    void 보정_범위는_빈칸과_공백뿐이다() {
        assertThat(DisplayEdits.onlyAllowed("각의 크 기", "각의 크기□")).isTrue();
        assertThat(DisplayEdits.onlyAllowed("각의 크기", "각도의 크기")).isFalse();
    }

    @Test
    void 다른_글자를_바꾸는_편집은_적용_범위_검사를_통과하지_못한다() {
        String body = "값";
        String shown = DisplayEdits.apply(body, List.of(new DisplayEdits.Edit(0, 1, "다른")));
        assertThat(DisplayEdits.onlyAllowed(body, shown)).isFalse();
    }

    @Test
    void 빈칸_문제가_아니면_box가_있어도_넣지_않는다() {
        line("text", "", "다음", 100, 100, 60);
        line("form_field", "box", "", 170, 100, 50);
        line("text", "continues_line_space", "그림에서 값을 구하시오.", 225, 100, 400);
        assertThat(run("다음 그림에서 값을 구하시오.")).isEmpty();
    }

    @Test
    void 수식_안에는_빈칸을_넣지_않는다() {
        line("text", "", "\\(x=", 100, 100, 60);
        line("form_field", "box", "", 170, 100, 50);
        assertThat(run("안에 알맞은 수: \\(x= \\mathrm{cm}\\)")).isEmpty();
    }

    @Test
    void 같은_줄에_나란한_칸_사이의_공백은_빼지_않는다() {
        line("text", "", "오각뿔", 100, 100, 100);
        line("text", "continues_line_space", "오각기둥", 300, 100, 100);
        layer.add(new TextLine("오각뿔", 100, 110, 100, 10, 10, false));
        assertThat(run("오각뿔 오각기둥")).isEmpty();
    }
}
