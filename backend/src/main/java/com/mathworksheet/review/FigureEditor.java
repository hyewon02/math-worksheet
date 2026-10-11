package com.mathworksheet.review;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * 그림 손질(설계서 9장): 회전 → 흑백 정리 → 지우개. 처음 그림은 바꾸지 않고 새 그림을 만든다.
 * 그림 속 글자(점 이름·눈금)는 그림의 일부로 남는다. 도형을 다시 그리거나 AI로 지우지 않는다(설계서 9장).
 */
public final class FigureEditor {

    /** 흑백 정리: 밝기 분포에서 이 비율 아래를 "선(검정)" 기준으로 */
    static final double INK_PERCENTILE = 0.05;
    /** 이 비율 위를 "종이(흰색)" 기준으로. 그림은 대부분 종이라 종이 밝기 안쪽을 잡는다 */
    static final double PAPER_PERCENTILE = 0.60;
    /** 늘린 뒤 이보다 밝으면 흰색(배경의 얼룩·그림자 제거) */
    static final int WHITE_CUTOFF = 200;

    private FigureEditor() {
    }

    public static BufferedImage apply(BufferedImage original, FigureRecipe recipe) {
        BufferedImage image = rotate(original, recipe.rotate());
        if (recipe.cleanup()) {
            image = cleanup(image);
        }
        if (!recipe.erase().isEmpty()) {
            image = erase(image, recipe.erase());
        }
        return image;
    }

    /** 회전. 돌린 그림이 다 들어가게 캔버스를 키우고 빈 곳은 흰색 */
    static BufferedImage rotate(BufferedImage src, double degrees) {
        double d = degrees % 360;
        if (d == 0) {
            return copy(src);
        }
        double rad = Math.toRadians(d);
        double sin = Math.abs(Math.sin(rad));
        double cos = Math.abs(Math.cos(rad));
        int w = src.getWidth();
        int h = src.getHeight();
        int nw = (int) Math.round(w * cos + h * sin);
        int nh = (int) Math.round(w * sin + h * cos);
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, nw, nh);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        AffineTransform t = new AffineTransform();
        t.translate(nw / 2.0, nh / 2.0);
        t.rotate(rad);
        t.translate(-w / 2.0, -h / 2.0);
        g.drawImage(src, t, null);
        g.dispose();
        return out;
    }

    /**
     * 흑백 정리: 회색 밝기로 바꾸고, 선(어두운 5%)~종이(밝은 쪽) 사이를 0~255로 늘린 뒤 종이에 가까운 것은 흰색으로.
     * 폰 사진의 회색 배경·그림자가 인쇄에서 회색으로 나오는 것을 막는다.
     */
    static BufferedImage cleanup(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        int[] lum = new int[w * h];
        int[] histogram = new int[256];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = src.getRGB(x, y);
                int v = (int) Math.round(0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF));
                lum[y * w + x] = v;
                histogram[v]++;
            }
        }
        int ink = percentile(histogram, lum.length, INK_PERCENTILE);
        int paper = percentile(histogram, lum.length, PAPER_PERCENTILE);
        if (paper - ink < 24) {
            // 대비가 거의 없는 그림(거의 빈 그림 등)은 밝기만 회색으로
            paper = Math.min(255, ink + 24);
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < lum.length; i++) {
            int v = (int) Math.round((lum[i] - ink) * 255.0 / (paper - ink));
            v = Math.max(0, Math.min(255, v));
            if (v >= WHITE_CUTOFF) {
                v = 255;
            } else {
                // 선은 조금 더 진하게
                v = (int) Math.round(255 * Math.pow(v / 255.0, 1.4));
            }
            out.setRGB(i % w, i / w, (v << 16) | (v << 8) | v);
        }
        return out;
    }

    /** 지우개: 흰색 둥근 붓으로 자국을 따라 칠한다 */
    public static BufferedImage erase(BufferedImage src, List<FigureRecipe.Stroke> strokes) {
        BufferedImage out = copy(src);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (FigureRecipe.Stroke s : strokes) {
            if (s.points().isEmpty()) {
                continue;
            }
            g.setStroke(new BasicStroke(Math.max(1, s.width()), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Double path = new Path2D.Double();
            List<Integer> first = s.points().get(0);
            path.moveTo(first.get(0), first.get(1));
            for (List<Integer> p : s.points()) {
                path.lineTo(p.get(0), p.get(1));
            }
            g.draw(path);
        }
        g.dispose();
        return out;
    }

    private static int percentile(int[] histogram, int total, double ratio) {
        long target = Math.round(total * ratio);
        long seen = 0;
        for (int v = 0; v < 256; v++) {
            seen += histogram[v];
            if (seen >= target) {
                return v;
            }
        }
        return 255;
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, out.getWidth(), out.getHeight());
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }
}
