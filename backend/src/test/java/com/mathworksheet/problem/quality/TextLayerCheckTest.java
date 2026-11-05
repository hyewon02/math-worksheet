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

/** 가짜 줄 데이터로 글자 층 대조를 확인한다(좌표 배율 1) */
class TextLayerCheckTest {

    private final List<Line> lines = new ArrayList<>();
    private final List<TextLine> layer = new ArrayList<>();

    private void row(String mathpix, String layerText) {
        int y = 100 + lines.size() * 60;
        lines.add(new Line("l" + lines.size(), null, "text", "", mathpix, new Region(100, y, 500, 40), 1, 28, 1));
        if (layerText != null) {
            layer.add(new TextLine(layerText, 100, y + 10, 500, 10));
        }
    }

    private List<PdfProblemSplitter.PageInput> pages() {
        return List.of(new PdfProblemSplitter.PageInput(new MathpixPage(1, 1000, 1400, List.copyOf(lines)),
                new PageText(1, 1000, 1400, List.copyOf(layer)), 1));
    }

    @Test
    void 글자가_깨진_줄을_찾아_원본_글자를_사유에_보여_준다() {
        String t = "(2) 저 \\(n\\) 각혀의 하 내각의 크기느";
        row(t, "⑵ 정n각형의 한 내각의 크기는");
        assertThat(TextLayerCheck.diffs(t, pages())).singleElement().satisfies(d -> assertThat(d.missing()).isEqualTo(4));
        assertThat(TextLayerCheck.reason(t, pages())).contains("정n각형의 한 내각의 크기는");
    }

    @Test
    void 글자가_같으면_띄어쓰기와_수식이_달라도_표시하지_않는다() {
        String t = "오른쪽 그림에서 \\(\\angle x\\) 의 크기를 구하시오.";
        row(t, "오른쪽 그림에서Cx의 크기를 구하시오.");
        assertThat(TextLayerCheck.reason(t, pages())).isNull();
    }

    @Test
    void 글자_층의_기호_글자는_풀어서_비교한다() {
        String t = "(나)에 같은 양의 물이 들어 있다.";
        row(t, "㈏에 같은 양의 물이 들어 있다.");
        assertThat(TextLayerCheck.reason(t, pages())).isNull();
    }

    @Test
    void 글자_층이_없거나_한글이_없으면_근거가_없어_표시하지_않는다() {
        row("글자 층이 없는 줄입니다", null);
        row("글자 층이 깨진 줄입니다", "abc 123");
        assertThat(TextLayerCheck.reason("글자 층이 없는 줄입니다 글자 층이 깨진 줄입니다", pages())).isNull();
    }

    @Test
    void 본문에_없는_옆_문제의_줄은_보지_않는다() {
        row("다른 문제의 깨진 줄이다", "다른 문제의 바른 줄이다");
        assertThat(TextLayerCheck.reason("이 문제의 본문", pages())).isNull();
    }

    @Test
    void 한글이_아주_적은_줄은_비교하지_않는다() {
        row("저 x", "정 x");
        assertThat(TextLayerCheck.reason("저 x", pages())).isNull();
    }
}
