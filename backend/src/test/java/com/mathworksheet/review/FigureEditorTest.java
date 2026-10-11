package com.mathworksheet.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

class FigureEditorTest {

    /** 폰 사진처럼 회색 종이 위에 짙은 회색 선 */
    static BufferedImage grayPaper() {
        BufferedImage img = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(185, 185, 180));
        g.fillRect(0, 0, 200, 100);
        g.setColor(new Color(70, 70, 70));
        g.fillRect(20, 45, 160, 8);
        g.dispose();
        return img;
    }

    static int gray(BufferedImage img, int x, int y) {
        return img.getRGB(x, y) & 0xFF;
    }

    @Test
    void 흑백_정리는_회색_종이를_하얗게_하고_선은_진하게_남긴다() {
        BufferedImage out = FigureEditor.apply(grayPaper(), new FigureRecipe(true, 0, List.of()));

        assertThat(gray(out, 5, 5)).isEqualTo(255);
        assertThat(gray(out, 100, 49)).isLessThan(40);
    }

    @Test
    void 구십도_돌리면_가로세로가_바뀌고_조금_돌리면_빈_곳은_흰색이다() {
        BufferedImage turned = FigureEditor.apply(grayPaper(), new FigureRecipe(false, 90, List.of()));
        assertThat(turned.getWidth()).isEqualTo(100);
        assertThat(turned.getHeight()).isEqualTo(200);

        BufferedImage tilted = FigureEditor.apply(grayPaper(), new FigureRecipe(false, 5, List.of()));
        assertThat(tilted.getWidth()).isGreaterThan(200);
        assertThat(tilted.getRGB(0, 0) & 0xFFFFFF).isEqualTo(0xFFFFFF);
    }

    @Test
    void 지우개는_지나간_자리를_흰색으로_칠한다() {
        FigureRecipe recipe = new FigureRecipe(false, 0,
                List.of(new FigureRecipe.Stroke(12, List.of(List.of(90, 49), List.of(110, 49)))));

        BufferedImage out = FigureEditor.apply(grayPaper(), recipe);

        assertThat(out.getRGB(100, 49) & 0xFFFFFF).isEqualTo(0xFFFFFF);
        assertThat(gray(out, 30, 49)).isEqualTo(70);
    }

    @Test
    void 손질하지_않으면_그림이_그대로다() {
        BufferedImage src = grayPaper();
        BufferedImage out = FigureEditor.apply(src, FigureRecipe.NONE);

        assertThat(out.getRGB(5, 5)).isEqualTo(src.getRGB(5, 5));
        assertThat(FigureRecipe.NONE.isEmpty()).isTrue();
        assertThat(new FigureRecipe(false, 360, List.of()).isEmpty()).isTrue();
    }
}
