package com.mathworksheet.pdf.inspect;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.pdf.TestPdfs;
import com.mathworksheet.pdf.inspect.PdfInspector.Inspection;
import com.mathworksheet.pdf.inspect.PdfInspector.PageInfo;

class PdfInspectorTest {

    @TempDir
    Path dir;

    @Test
    void 꼬리말에서_인쇄_쪽_번호를_찾고_번호_없는_앞쪽은_거꾸로_센다() {
        TestPdfs pdf = TestPdfs.create();
        pdf.page().text("Unit V", 100, 100);
        pdf.page().text("01 Find the angle", 100, 200).text("190 V. Figures", 40, 735);
        pdf.page().text("02 Find the length", 100, 200).text("1. Plane figures 191", 400, 735);
        Inspection r = PdfInspector.inspect(pdf.save(dir.resolve("a.pdf")));

        assertThat(r.pageCount()).isEqualTo(3);
        assertThat(r.labelsUsable()).isFalse();
        assertThat(r.pages()).extracting(PageInfo::printed).containsExactly(189, 190, 191);
        assertThat(r.pages().get(0).printedSource()).isEqualTo(PrintedPages.Source.INFERRED_EDGE);
    }

    @Test
    void 쪽_레이블이_실제_번호면_그대로_쓴다() {
        TestPdfs pdf = TestPdfs.create().labelsFrom(150);
        pdf.page().text("first", 100, 100);
        pdf.page().text("second", 100, 100);
        Inspection r = PdfInspector.inspect(pdf.save(dir.resolve("b.pdf")));

        assertThat(r.labelsUsable()).isTrue();
        assertThat(r.pages()).extracting(PageInfo::printed).containsExactly(150, 151);
    }

    @Test
    void 재단_여백이_있어도_글자_좌표는_CropBox_왼쪽_위_기준이다() {
        TestPdfs pdf = TestPdfs.create().bleed(28);
        pdf.page().text("here", 100, 50);
        Path file = pdf.save(dir.resolve("c.pdf"));
        try (var doc = org.apache.pdfbox.Loader.loadPDF(file.toFile())) {
            PageText t = TextLayerReader.read(doc, 1);
            assertThat(t.width()).isEqualTo(595);
            TextLine line = t.lines().getFirst();
            assertThat(line.text()).isEqualTo("here");
            assertThat(line.x()).isBetween(99.0, 101.0);
            assertThat(line.y()).isBetween(48.0, 62.0);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void 한글이_깨진_글자_층은_한글_비율이_낮다() {
        PageText ok = new PageText(1, 600, 800, List.of(new TextLine("다음 그림에서 각의 크기를 구하시오. 단위 ù Û", 0, 0, 1, 1)));
        PageText broken = new PageText(2, 600, 800, List.of(new TextLine("਋ܻ‫ח‬઱߸ী੓‫ח‬Ѥ ઁޙ", 0, 0, 1, 1)));
        assertThat(ok.letters().other()).isZero();
        assertThat((double) broken.letters().hangul() / broken.letters().total()).isLessThan(PdfInspector.BROKEN_HANGUL_RATIO);
    }
}
