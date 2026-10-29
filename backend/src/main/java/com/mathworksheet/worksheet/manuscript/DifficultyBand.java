package com.mathworksheet.worksheet.manuscript;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * 첫 쪽 난이도 띠 그래프(설계서 8장 "첫 쪽 난이도 정리" ①). 가로 막대 하나를 하·중·상 칸으로 나누고 칸 너비를 문항 수에
 * 비례시킨다. 흑백 인쇄에서도 구분되도록 칸마다 밝기와 무늬를 다르게 한다(하: 흰 바탕 점, 중: 옅은 회색 빗금, 상: 짙은 회색).
 * 칸 안에 "중 12 (60%)"처럼 개수와 비율을 쓰고, 칸이 좁아 글자가 안 들어가면 아래 범례 줄에서 읽게 한다.
 * <p>
 * 회색조 PNG(300dpi 기준 픽셀)를 만든다. 원고에는 cm 너비로 넣는다.
 */
public final class DifficultyBand {

    /** 원고 속 띠 그래프 경로. 문제 그림 표시(p0123_1 같은 이름)와 겹치지 않는 이름 */
    public static final String PATH = "images/difficulty-band.png";

    public static final List<String> LEVELS = List.of("하", "중", "상");

    private static final double DPI = 300;
    private static final double BAR_CM = 0.75;
    private static final double LEGEND_CM = 0.55;

    /** 하·중·상 문항 수 */
    public record Counts(int low, int mid, int high) {

        public int total() {
            return low + mid + high;
        }

        public int of(int level) {
            return switch (level) {
                case 0 -> low;
                case 1 -> mid;
                default -> high;
            };
        }

        /** 정수 %(반올림). 합이 100이 아닐 수 있다 */
        public int percent(int level) {
            return total() == 0 ? 0 : (int) Math.round(of(level) * 100.0 / total());
        }
    }

    private DifficultyBand() {
    }

    /** @param widthCm 원고에 넣을 그림 너비(cm). 픽셀 수는 300dpi 기준으로 정한다 */
    public static byte[] png(Counts counts, double widthCm) {
        int width = px(widthCm);
        int barHeight = px(BAR_CM);
        int legendHeight = px(LEGEND_CM);
        int pad = 4;
        int height = barHeight + legendHeight + pad * 2;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            Font font = font(Font.BOLD, barHeight * 0.42f);
            Font legendFont = font(Font.PLAIN, legendHeight * 0.55f);

            // 막대
            int left = pad;
            int barWidth = width - pad * 2;
            int top = pad;
            int total = Math.max(1, counts.total());
            int x = left;
            int used = 0;
            for (int level = 0; level < 3; level++) {
                int n = counts.of(level);
                if (n == 0) {
                    continue;
                }
                used += n;
                int end = used == counts.total() ? left + barWidth : left + (int) Math.round(barWidth * (double) used / total);
                Rectangle cell = new Rectangle(x, top, end - x, barHeight);
                fill(g, level, cell);
                g.setColor(Color.BLACK);
                g.setStroke(new BasicStroke(3f));
                g.draw(cell);
                label(g, font, level, cell, new String[] {
                        LEVELS.get(level) + " " + n + " (" + counts.percent(level) + "%)",
                        LEVELS.get(level) + " " + n,
                        LEVELS.get(level)});
                x = end;
            }
            if (counts.total() == 0) {
                g.setColor(Color.BLACK);
                g.setStroke(new BasicStroke(3f));
                g.drawRect(left, top, barWidth, barHeight);
            }

            // 범례: 무늬 견본 + "하 5문항 (25%)"
            int legendTop = top + barHeight + pad;
            int column = barWidth / 3;
            int box = (int) (legendHeight * 0.5);
            int swatchWidth = (int) (box * 1.6);
            String[] texts = new String[3];
            for (int level = 0; level < 3; level++) {
                texts[level] = LEVELS.get(level) + " " + counts.of(level) + "문항 (" + counts.percent(level) + "%)";
            }
            // 범례 글자가 한 칸(막대 너비의 1/3)에 들어갈 때까지 줄인다
            float size = legendFont.getSize2D();
            FontMetrics fm;
            while (true) {
                g.setFont(legendFont.deriveFont(size));
                fm = g.getFontMetrics();
                int widest = 0;
                for (String t : texts) {
                    widest = Math.max(widest, fm.stringWidth(t));
                }
                if (widest + swatchWidth + 30 <= column || size <= 12) {
                    break;
                }
                size -= 1;
            }
            for (int level = 0; level < 3; level++) {
                int cx = left + column * level;
                int by = legendTop + (legendHeight - box) / 2;
                Rectangle swatch = new Rectangle(cx + 6, by, swatchWidth, box);
                fill(g, level, swatch);
                g.setColor(Color.BLACK);
                g.setStroke(new BasicStroke(2f));
                g.draw(swatch);
                String text = texts[level];
                g.setColor(Color.BLACK);
                g.drawString(text, swatch.x + swatch.width + 10, legendTop + (legendHeight + fm.getAscent() - fm.getDescent()) / 2);
            }
        } finally {
            g.dispose();
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("띠 그래프를 만들 수 없습니다", e);
        }
    }

    /** 칸 채우기: 밝기 + 무늬로 흑백에서도 구분 */
    private static void fill(Graphics2D g, int level, Rectangle r) {
        Shape clip = g.getClip();
        g.clip(r);
        switch (level) {
            case 0 -> {
                g.setColor(Color.WHITE);
                g.fill(r);
                g.setColor(new Color(110, 110, 110));
                int step = 14;
                for (int yy = r.y + step / 2; yy < r.y + r.height; yy += step) {
                    int shift = ((yy - r.y) / step) % 2 == 0 ? 0 : step / 2;
                    for (int xx = r.x + step / 2 + shift; xx < r.x + r.width; xx += step) {
                        g.fillOval(xx - 2, yy - 2, 5, 5);
                    }
                }
            }
            case 1 -> {
                g.setColor(new Color(205, 205, 205));
                g.fill(r);
                g.setColor(new Color(90, 90, 90));
                g.setStroke(new BasicStroke(2.5f));
                int step = 16;
                for (int k = -r.height; k < r.width; k += step) {
                    g.drawLine(r.x + k, r.y + r.height, r.x + k + r.height, r.y);
                }
            }
            default -> {
                g.setColor(new Color(70, 70, 70));
                g.fill(r);
            }
        }
        g.setClip(clip);
    }

    /** 칸 안 글자: 들어가는 가장 긴 문구. 밝은 칸은 흰 바탕 상자 위 검은 글자, 짙은 칸은 흰 글자 */
    private static void label(Graphics2D g, Font font, int level, Rectangle cell, String[] candidates) {
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        int margin = 10;
        for (String text : candidates) {
            int w = fm.stringWidth(text);
            if (w + margin * 2 > cell.width) {
                continue;
            }
            int tx = cell.x + (cell.width - w) / 2;
            int ty = cell.y + (cell.height + fm.getAscent() - fm.getDescent()) / 2;
            if (level == 2) {
                g.setColor(Color.WHITE);
            } else {
                g.setColor(Color.WHITE);
                g.fillRect(tx - 6, cell.y + (cell.height - fm.getHeight()) / 2, w + 12, fm.getHeight());
                g.setColor(Color.BLACK);
            }
            g.drawString(text, tx, ty);
            return;
        }
    }

    /** 한글을 그릴 수 있는 글꼴(학원 PC는 Windows라 맑은 고딕) */
    private static Font font(int style, float size) {
        String[] names = {"Malgun Gothic", "맑은 고딕", "NanumGothic", "Noto Sans CJK KR", "Gulim", Font.DIALOG};
        List<String> available = List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String name : names) {
            if (available.contains(name) || Font.DIALOG.equals(name)) {
                Font f = new Font(name, style, Math.round(size));
                if (f.canDisplayUpTo("하중상문항") < 0) {
                    return f;
                }
            }
        }
        return new Font(Font.DIALOG, style, Math.round(size));
    }

    private static int px(double cm) {
        return (int) Math.round(cm / 2.54 * DPI);
    }
}
