package com.mathworksheet.figuretemplate;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * 그림 틀이 그리는 도화지. 좌표는 mm, y는 위가 +(수학 좌표). 모은 선·글자의 범위에 여백을 더해 600dpi 회색조 PNG로 그린다.
 * <p>
 * 선 굵기·글자는 원본 PDF 그림(교과서 600dpi 렌더링)과 어울리게 정했다: 본선 0.2mm, 보조선 0.13mm, 글자 약 9.5pt
 * (숫자·기호는 Times New Roman, 한 글자 영문은 기울임, 한글은 바탕). 흑백만 쓴다.
 */
final class Sketch {

    static final double DPI = 600;
    static final double PX_PER_MM = DPI / 25.4;
    /** 글자 크기(mm). 약 9.5pt */
    static final double FONT_MM = 3.35;
    static final double LINE = 0.2;
    static final double THIN = 0.13;
    static final double MARGIN = 1.2;
    /** 2단 단 너비(cm)보다 넓게 그리지 않는다 */
    static final double MAX_WIDTH_CM = 8.0;

    private static final String LATIN = pick("Times New Roman", Font.SERIF);
    private static final String HANGUL = pick("바탕", "Batang", "NanumMyeongjo", Font.SERIF);

    private record Stroke(Shape shape, double width, boolean dashed, boolean fill, boolean gray) {

        Stroke(Shape shape, double width, boolean dashed, boolean fill) {
            this(shape, width, dashed, fill, false);
        }
    }

    private record Text(String text, double cx, double cy, double scale) {
    }

    private final List<Stroke> strokes = new ArrayList<>();
    private final List<Text> texts = new ArrayList<>();
    private final FontRenderContext frc = new FontRenderContext(new AffineTransform(), true, true);

    // ---------- 모양 ----------

    void line(double x1, double y1, double x2, double y2) {
        strokes.add(new Stroke(new Line2D.Double(x1, y1, x2, y2), LINE, false, false));
    }

    void thin(double x1, double y1, double x2, double y2) {
        strokes.add(new Stroke(new Line2D.Double(x1, y1, x2, y2), THIN, false, false));
    }

    void dashed(double x1, double y1, double x2, double y2) {
        strokes.add(new Stroke(new Line2D.Double(x1, y1, x2, y2), THIN, true, false));
    }

    /** 회색 가는 선(모눈) */
    void grid(double x1, double y1, double x2, double y2) {
        strokes.add(new Stroke(new Line2D.Double(x1, y1, x2, y2), 0.08, false, false, true));
    }

    void shape(Shape shape, double width) {
        strokes.add(new Stroke(shape, width, false, false));
    }

    void polygon(double[] xs, double[] ys) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(xs[0], ys[0]);
        for (int i = 1; i < xs.length; i++) {
            p.lineTo(xs[i], ys[i]);
        }
        p.closePath();
        shape(p, LINE);
    }

    void circle(double cx, double cy, double r) {
        shape(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r), LINE);
    }

    void dot(double cx, double cy, double r, boolean filled) {
        Ellipse2D.Double e = new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r);
        if (filled) {
            strokes.add(new Stroke(e, 0, false, true));
        } else {
            // 속이 빈 점: 흰색으로 채운 뒤 테두리
            strokes.add(new Stroke(e, -1, false, true));
            strokes.add(new Stroke(e, THIN, false, false));
        }
    }

    /** 수학 각도(도, 반시계)로 중심 (cx, cy) 반지름 r의 호 */
    void arc(double cx, double cy, double r, double startDeg, double extentDeg, double width) {
        // y를 뒤집어 그리므로 Java2D 각도와 같은 방향이 된다(그릴 때 y 반전)
        shape(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, -startDeg - extentDeg, extentDeg, Arc2D.OPEN), width);
    }

    /** 끝 (x2, y2)에 화살촉이 있는 선(축) */
    void arrow(double x1, double y1, double x2, double y2) {
        line(x1, y1, x2, y2);
        head(x2, y2, Math.atan2(y2 - y1, x2 - x1), 1.8);
    }

    /** 끝점 (x2, y2)에서 방향 a(라디안)를 향하는 화살촉(길이 len mm) */
    void head(double x2, double y2, double a, double len) {
        double spread = Math.toRadians(20);
        Path2D.Double head = new Path2D.Double();
        head.moveTo(x2, y2);
        head.lineTo(x2 - len * Math.cos(a - spread), y2 - len * Math.sin(a - spread));
        head.lineTo(x2 - len * 0.6 * Math.cos(a), y2 - len * 0.6 * Math.sin(a));
        head.lineTo(x2 - len * Math.cos(a + spread), y2 - len * Math.sin(a + spread));
        head.closePath();
        strokes.add(new Stroke(head, 0, false, true));
    }

    /** 각 표시(호). 꼭짓점 (vx, vy)에서 방향 a1→a2(도, 반시계)로 */
    void angleMark(double vx, double vy, double a1, double a2, double r) {
        double extent = normalize(a2 - a1);
        arc(vx, vy, r, a1, extent, THIN);
    }

    /** 직각 표시(작은 정사각형). a1, a2는 두 변 방향(도) */
    void rightAngle(double vx, double vy, double a1, double a2, double size) {
        double ux = Math.cos(Math.toRadians(a1)) * size;
        double uy = Math.sin(Math.toRadians(a1)) * size;
        double wx = Math.cos(Math.toRadians(a2)) * size;
        double wy = Math.sin(Math.toRadians(a2)) * size;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(vx + ux, vy + uy);
        p.lineTo(vx + ux + wx, vy + uy + wy);
        p.lineTo(vx + wx, vy + wy);
        shape(p, THIN);
    }

    // ---------- 글자 ----------

    /** 글자 가운데를 (cx, cy)에 둔다 */
    void text(String text, double cx, double cy) {
        text(text, cx, cy, 1.0);
    }

    /** 작은 글자(눈금 숫자 등, scale = 글자 크기 배율) */
    void text(String text, double cx, double cy, double scale) {
        if (text != null && !text.isEmpty()) {
            texts.add(new Text(text, cx, cy, scale));
        }
    }

    /** 작은 글자를 점에서 방향으로 띄워 둔다 */
    void smallLabel(String text, double px, double py, double dx, double dy, double gap, double scale) {
        double len = Math.hypot(dx, dy);
        dx /= len;
        dy /= len;
        double[] size = size(text, scale);
        double extent = Math.abs(dx) * size[0] / 2 + Math.abs(dy) * size[1] / 2;
        text(text, px + dx * (gap + extent), py + dy * (gap + extent), scale);
    }

    /** 점 (px, py)에서 방향 (dx, dy)로 gap만큼 떨어진 곳에 글자 상자가 닿게 둔다 */
    void label(String text, double px, double py, double dx, double dy, double gap) {
        if (text == null || text.isEmpty()) {
            return;
        }
        double len = Math.hypot(dx, dy);
        if (len == 0) {
            text(text, px, py);
            return;
        }
        dx /= len;
        dy /= len;
        double[] size = size(text);
        double extent = Math.abs(dx) * size[0] / 2 + Math.abs(dy) * size[1] / 2;
        text(text, px + dx * (gap + extent), py + dy * (gap + extent));
    }

    /** 방향(도)으로 label */
    void labelDir(String text, double px, double py, double deg, double gap) {
        label(text, px, py, Math.cos(Math.toRadians(deg)), Math.sin(Math.toRadians(deg)), gap);
    }

    /** 글자 상자 너비·높이(mm) */
    double[] size(String text) {
        return size(text, 1.0);
    }

    double[] size(String text, double scale) {
        double w = 0;
        for (Run r : runs(text, scale)) {
            w += r.font().getStringBounds(r.text(), frc).getWidth();
        }
        return new double[] {w / PX_PER_MM, FONT_MM * scale * 0.78};
    }

    private record Run(String text, Font font) {
    }

    /** 글꼴 조각: 한글은 바탕, 한 글자짜리 영문은 기울임(변수), 그 밖(숫자·기호·cm 같은 단위)은 바로 선 글자 */
    private static List<Run> runs(String text, double scale) {
        float px = (float) (FONT_MM * scale * PX_PER_MM);
        Font latin = new Font(LATIN, Font.PLAIN, 1).deriveFont(px);
        Font italic = new Font(LATIN, Font.ITALIC, 1).deriveFont(px);
        Font hangul = new Font(HANGUL, Font.PLAIN, 1).deriveFont(px);
        List<Run> out = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            int j = i + 1;
            if (isHangul(c)) {
                while (j < text.length() && isHangul(text.charAt(j))) {
                    j++;
                }
                out.add(new Run(text.substring(i, j), hangul));
            } else if (isLatinLetter(c)) {
                while (j < text.length() && isLatinLetter(text.charAt(j))) {
                    j++;
                }
                out.add(new Run(text.substring(i, j), j - i == 1 ? italic : latin));
            } else {
                while (j < text.length() && !isHangul(text.charAt(j)) && !isLatinLetter(text.charAt(j))) {
                    j++;
                }
                String s = text.substring(i, j);
                out.add(new Run(s, latin.canDisplayUpTo(s) == -1 ? latin : hangul));
            }
            i = j;
        }
        return out;
    }

    private static boolean isHangul(char c) {
        return c >= 0xAC00 && c <= 0xD7A3 || c >= 0x3130 && c <= 0x318F;
    }

    private static boolean isLatinLetter(char c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
    }

    // ---------- 그리기 ----------

    FigureTemplates.Rendered render(Path out) {
        Rectangle2D bounds = null;
        for (Stroke s : strokes) {
            Rectangle2D b = s.shape().getBounds2D();
            double pad = Math.max(s.width(), 0) / 2;
            b = new Rectangle2D.Double(b.getX() - pad, b.getY() - pad, b.getWidth() + 2 * pad, b.getHeight() + 2 * pad);
            bounds = bounds == null ? b : bounds.createUnion(b);
        }
        for (Text t : texts) {
            double[] size = size(t.text(), t.scale());
            Rectangle2D b = new Rectangle2D.Double(t.cx() - size[0] / 2, t.cy() - size[1] / 2, size[0], size[1]);
            bounds = bounds == null ? b : bounds.createUnion(b);
        }
        if (bounds == null) {
            throw new IllegalStateException("그릴 것이 없습니다");
        }
        double minX = bounds.getMinX() - MARGIN;
        double maxY = bounds.getMaxY() + MARGIN;
        int w = (int) Math.ceil((bounds.getWidth() + 2 * MARGIN) * PX_PER_MM);
        int h = (int) Math.ceil((bounds.getHeight() + 2 * MARGIN) * PX_PER_MM);
        if (w / DPI * 2.54 > MAX_WIDTH_CM + 0.01) {
            throw new IllegalArgumentException("그림이 단 너비보다 넓습니다(" + String.format("%.1f", w / DPI * 2.54) + "cm)");
        }

        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        var g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            // mm(y 위가 +) → px(y 아래가 +)
            AffineTransform toPx = new AffineTransform(PX_PER_MM, 0, 0, -PX_PER_MM, -minX * PX_PER_MM, maxY * PX_PER_MM);
            for (Stroke s : strokes) {
                Shape px = toPx.createTransformedShape(s.shape());
                if (s.fill()) {
                    g.setColor(s.width() < 0 ? Color.WHITE : Color.BLACK);
                    g.fill(px);
                    continue;
                }
                g.setColor(s.gray() ? new Color(150, 150, 150) : Color.BLACK);
                float width = (float) (s.width() * PX_PER_MM);
                g.setStroke(s.dashed()
                        ? new BasicStroke(width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                        new float[] {(float) (1.0 * PX_PER_MM), (float) (0.7 * PX_PER_MM)}, 0f)
                        : new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_MITER));
                g.draw(px);
            }
            g.setColor(Color.BLACK);
            for (Text t : texts) {
                double[] size = size(t.text(), t.scale());
                double x = (t.cx() - size[0] / 2 - minX) * PX_PER_MM;
                // 숫자·대문자 높이(글자 크기의 약 0.68)의 가운데를 cy에
                double baseline = (maxY - t.cy()) * PX_PER_MM + FONT_MM * t.scale() * 0.68 * PX_PER_MM / 2;
                for (Run r : runs(t.text(), t.scale())) {
                    g.setFont(r.font());
                    g.drawString(r.text(), (float) x, (float) baseline);
                    x += r.font().getStringBounds(r.text(), frc).getWidth();
                }
            }
        } finally {
            g.dispose();
        }
        try {
            Path parent = out.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            ImageIO.write(img, "png", out.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("그림을 저장할 수 없습니다: " + out, e);
        }
        return new FigureTemplates.Rendered(out, w, h, Math.round(w / DPI * 2.54 * 100) / 100.0);
    }

    /** 0 이상 360 미만 */
    static double normalize(double deg) {
        double d = deg % 360;
        return d < 0 ? d + 360 : d;
    }

    private static String pick(String... names) {
        List<String> installed = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (String n : names) {
            if (installed.contains(n)) {
                return n;
            }
        }
        return names[names.length - 1];
    }
}
