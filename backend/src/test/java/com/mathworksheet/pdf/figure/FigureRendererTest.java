package com.mathworksheet.pdf.figure;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.pdf.TestPdfs;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.layout.MathpixPage.Line;
import com.mathworksheet.pdf.layout.MathpixPage.Region;
import com.mathworksheet.pdf.split.ExtractedProblem;
import com.mathworksheet.pdf.split.ExtractedProblem.MarkerKind;
import com.mathworksheet.pdf.split.ExtractedProblem.Markers;

class FigureRendererTest {

    @TempDir
    Path dir;

    /** 595pt 쪽을 Mathpix처럼 2067px로 본다(약 250dpi) */
    static final int MP_WIDTH = 2067;
    static final double PX_PER_PT = MP_WIDTH / 595.0;

    static Region px(double x, double y, double w, double h) {
        return new Region((int) (x * PX_PER_PT), (int) (y * PX_PER_PT), (int) (w * PX_PER_PT), (int) (h * PX_PER_PT));
    }

    static ExtractedProblem problem(ExtractedProblem.Figure... figures) {
        return new ExtractedProblem(null, "평가", 1, "1", 1, 100, "본문", new Markers(MarkerKind.NONE, 0, false), null, false,
                null, List.of(figures), List.of(1), 1, List.of());
    }

    @Test
    void 그림_영역을_600dpi_회색조로_원래_크기대로_잘라내고_재단_여백은_따로_맞추지_않는다() throws Exception {
        TestPdfs pdf = TestPdfs.create().bleed(28);
        pdf.page().box(100, 100, 120, 80);
        Path file = pdf.save(dir.resolve("a.pdf"));
        MathpixPage mp = new MathpixPage(1, MP_WIDTH, (int) (765 * PX_PER_PT), List.of());

        List<FigureRenderer.Rendered> r = FigureRenderer.render(file,
                List.of(problem(new ExtractedProblem.Figure("p1_1", 1, px(95, 95, 130, 90)))), Map.of(1, mp), dir.resolve("png"));

        FigureRenderer.Rendered f = r.getFirst();
        assertThat(f.widthCm()).isBetween(130 / 72.0 * 2.54, 130 / 72.0 * 2.54 + 0.2);
        BufferedImage img = ImageIO.read(f.file().toFile());
        assertThat(img.getType()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
        // 사각형 왼쪽 선(100pt)은 잘라낸 그림 안 5pt 언저리에 검게 있다
        int lineX = (int) Math.round((100 - 95 + 6 / PX_PER_PT) / 72.0 * 600);
        int midY = img.getHeight() / 2;
        boolean dark = false;
        for (int dx = -6; dx <= 6; dx++) {
            dark |= (img.getRGB(lineX + dx, midY) & 0xFF) < 128;
        }
        assertThat(dark).isTrue();
        assertThat(f.colorful()).isFalse();
    }

    @Test
    void 그림_안의_난이도_점은_지우고_아주_작은_그림은_뺀다() throws Exception {
        TestPdfs pdf = TestPdfs.create();
        pdf.page().box(100, 100, 120, 80).box(200, 105, 15, 10);
        Path file = pdf.save(dir.resolve("b.pdf"));
        Region dots = px(198, 103, 19, 14);
        MathpixPage mp = new MathpixPage(1, MP_WIDTH, (int) (765 * PX_PER_PT),
                List.of(new Line("d", null, "page_info", "", "●●○○○", dots, 1, 20, 1)));

        List<FigureRenderer.Rendered> r = FigureRenderer.render(file, List.of(problem(
                new ExtractedProblem.Figure("p1_1", 1, px(95, 95, 130, 90)),
                new ExtractedProblem.Figure("p1_2", 1, new Region(10, 10, 40, 40)))), Map.of(1, mp), dir.resolve("png"));

        BufferedImage img = ImageIO.read(r.get(0).file().toFile());
        // 지운 자리(작은 사각형 가운데)는 흰색
        int x = (int) Math.round((207.5 - 95 + 6 / PX_PER_PT) / 72.0 * 600);
        int y = (int) Math.round((110 - 95 + 6 / PX_PER_PT) / 72.0 * 600);
        assertThat(img.getRGB(x, y) & 0xFF).isGreaterThan(240);
        assertThat(r.get(1).file()).isNull();
        assertThat(r.get(1).skipped()).contains("작은 그림");
    }
}
