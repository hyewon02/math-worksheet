package com.mathworksheet.worksheet.manuscript;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class DifficultyBandTest {

    @Test
    void 회색조_PNG를_300dpi_기준_너비로_만든다() throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                DifficultyBand.png(new DifficultyBand.Counts(2, 4, 2), 7.6)));

        assertThat(image.getWidth()).isEqualTo((int) Math.round(7.6 / 2.54 * 300));
        assertThat(image.getColorModel().getNumComponents()).as("회색조").isEqualTo(1);
    }

    @Test
    void 칸마다_밝기가_달라_흑백에서도_구분된다() throws Exception {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(
                DifficultyBand.png(new DifficultyBand.Counts(1, 1, 1), 7.6)));
        int y = 12;   // 막대 위쪽(글자가 없는 줄)
        int third = image.getWidth() / 3;

        double low = mean(image, 10, third - 10, y);
        double mid = mean(image, third + 10, 2 * third - 10, y);
        double high = mean(image, 2 * third + 10, image.getWidth() - 10, y);

        assertThat(low).isGreaterThan(mid + 20);
        assertThat(mid).isGreaterThan(high + 40);
    }

    @Test
    void 비율은_반올림한_정수_퍼센트다() {
        DifficultyBand.Counts c = new DifficultyBand.Counts(1, 1, 1);

        assertThat(c.percent(0)).isEqualTo(33);
        assertThat(c.total()).isEqualTo(3);
        assertThat(new DifficultyBand.Counts(0, 0, 0).percent(1)).isZero();
    }

    private static double mean(BufferedImage image, int from, int to, int y) {
        long sum = 0;
        for (int x = from; x < to; x++) {
            sum += image.getRaster().getSample(x, y, 0);
        }
        return (double) sum / (to - from);
    }
}
