package com.mathworksheet.figuretemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleUnaryOperator;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 좌표평면 틀 공용: 보이는 범위, 축(화살표, x·y·O), 눈금과 숫자, 모눈, 점. 좌표 1칸의 길이(mm)는 범위에 맞춰 정한다.
 */
final class CoordinatePlane {

    static final Set<String> FIELDS = Set.of("xMin", "xMax", "yMin", "yMax", "grid", "xTicks", "yTicks", "points");
    static final String SCHEMA_PART = """
             "xMin":{"type":"integer","minimum":-12,"maximum":-1,"description":"보이는 x 범위의 왼쪽 끝(정수, -12~-1, 기본 -5)"},
             "xMax":{"type":"integer","minimum":1,"maximum":12,"description":"보이는 x 범위의 오른쪽 끝(정수, 1~12, 기본 5)"},
             "yMin":{"type":"integer","minimum":-12,"maximum":-1,"description":"보이는 y 범위의 아래 끝(정수, -12~-1, 기본 -5)"},
             "yMax":{"type":"integer","minimum":1,"maximum":12,"description":"보이는 y 범위의 위 끝(정수, 1~12, 기본 5)"},
             "grid":{"type":"boolean","description":"모눈(가는 회색 선)을 그릴지(기본 false)"},
             "xTicks":{"type":"array","items":{"type":"number"},"description":"x축에 숫자를 쓸 눈금(예: [-2, 3]). 빼면 범위가 좁을 때 -1을 뺀 모든 정수(원점 O와 겹치지 않게), 넓을 때 2칸마다. 빈 목록이면 숫자 없음"},
             "yTicks":{"type":"array","items":{"type":"number"},"description":"y축에 숫자를 쓸 눈금. 규칙은 xTicks와 같음"},
             "points":{"type":"array","maxItems":6,"description":"점 목록. 각 항목 {\\"x\\":수, \\"y\\":수, \\"label\\":\\"A\\", \\"guides\\":true(축까지 점선)}. 범위 안이어야 함","items":{"type":"object"}}""";
    static final double TICK_SCALE = 0.78;
    private static final Set<String> POINT_FIELDS = Set.of("x", "y", "label", "guides");

    final int xMin, xMax, yMin, yMax;
    /** 1칸 길이(mm) */
    final double unit;
    private final boolean grid;
    private final List<Double> xTicks, yTicks;
    private final List<JsonNode> points;
    private final Params p;

    CoordinatePlane(Params p) {
        this.p = p;
        xMin = p.integer("xMin", -12, -1, -5);
        xMax = p.integer("xMax", 1, 12, 5);
        yMin = p.integer("yMin", -12, -1, -5);
        yMax = p.integer("yMax", 1, 12, 5);
        int span = Math.max(xMax - xMin, yMax - yMin);
        unit = Math.min(4.2, 40.0 / span);
        grid = p.bool("grid", false);
        xTicks = ticks("xTicks", xMin, xMax);
        yTicks = ticks("yTicks", yMin, yMax);
        points = p.objects("points", 0, 6);
    }

    private List<Double> ticks(String name, int min, int max) {
        List<Double> out = new ArrayList<>();
        if (p.has(name)) {
            for (JsonNode v : p.numberList(name, 25)) {
                double t = p.number(v, name, min, max);
                if (t == 0) {
                    throw p.fail("'" + name + "'에 0은 넣지 않습니다(원점은 O로 표시)");
                }
                out.add(t);
            }
            return out;
        }
        int step = unit >= 3.4 ? 1 : 2;
        for (int t = min; t <= max; t++) {
            // -1은 원점 O와 겹치므로 기본으로는 숫자를 쓰지 않는다(필요하면 xTicks·yTicks로)
            if (t != 0 && t != -1 && t % step == 0) {
                out.add((double) t);
            }
        }
        return out;
    }

    double mx(double x) {
        return x * unit;
    }

    double my(double y) {
        return y * unit;
    }

    boolean inside(double x, double y) {
        return x >= xMin - 1e-9 && x <= xMax + 1e-9 && y >= yMin - 1e-9 && y <= yMax + 1e-9;
    }

    void drawAxes(Sketch s) {
        double left = mx(xMin) - unit * 0.5, right = mx(xMax) + unit * 0.7;
        double bottom = my(yMin) - unit * 0.5, top = my(yMax) + unit * 0.7;
        if (grid) {
            for (int x = xMin; x <= xMax; x++) {
                s.grid(mx(x), my(yMin), mx(x), my(yMax));
            }
            for (int y = yMin; y <= yMax; y++) {
                s.grid(mx(xMin), my(y), mx(xMax), my(y));
            }
        }
        s.arrow(left, 0, right, 0);
        s.arrow(0, bottom, 0, top);
        double tick = 0.5;
        for (int x = xMin; x <= xMax; x++) {
            if (x != 0) {
                s.thin(mx(x), -tick / 2, mx(x), tick / 2);
            }
        }
        for (int y = yMin; y <= yMax; y++) {
            if (y != 0) {
                s.thin(-tick / 2, my(y), tick / 2, my(y));
            }
        }
        for (double x : xTicks) {
            s.smallLabel(Params.fmt(x), mx(x), 0, 0, -1, 0.6, TICK_SCALE);
        }
        for (double y : yTicks) {
            s.smallLabel(Params.fmt(y), 0, my(y), -1, 0, 0.6, TICK_SCALE);
        }
        s.label("x", right, 0, 0.3, -1, 0.6);
        s.label("y", 0, top, 1, 0.2, 0.6);
        s.label("O", 0, 0, -1, -1, 0.3);
    }

    void drawPoints(Sketch s) {
        for (JsonNode node : points) {
            Params pt = p.child(node, "points", POINT_FIELDS);
            double x = pt.number("x", xMin, xMax);
            double y = pt.number("y", yMin, yMax);
            if (pt.bool("guides", false)) {
                if (y != 0) {
                    s.dashed(mx(x), 0, mx(x), my(y));
                }
                if (x != 0) {
                    s.dashed(0, my(y), mx(x), my(y));
                }
            }
            s.dot(mx(x), my(y), 0.55, true);
            double dx = x >= 0 ? 1 : -1, dy = y >= 0 ? 1 : -1;
            s.label(pt.label("label"), mx(x), my(y), dx, dy, 0.4);
        }
    }

    /** 곡선 f를 보이는 범위(조금 넉넉히) 안에서만 그리고, 표시 글자를 둘 끝점을 돌려준다(없으면 null) */
    double[] drawCurve(Sketch s, DoubleUnaryOperator f, double fromX, double toX) {
        double pad = 0.3;
        double lo = yMin - pad, hi = yMax + pad;
        int steps = 600;
        java.awt.geom.Path2D.Double path = null;
        double[] last = null;
        double[] best = null;
        for (int i = 0; i <= steps; i++) {
            double x = fromX + (toX - fromX) * i / steps;
            double y = f.applyAsDouble(x);
            boolean in = y >= lo && y <= hi && Double.isFinite(y);
            if (in) {
                if (path == null) {
                    path = new java.awt.geom.Path2D.Double();
                    path.moveTo(mx(x), my(y));
                } else {
                    path.lineTo(mx(x), my(y));
                }
                last = new double[] {x, y};
            } else if (path != null) {
                s.shape(path, Sketch.LINE);
                path = null;
                best = last;
            }
        }
        if (path != null) {
            s.shape(path, Sketch.LINE);
            best = last;
        }
        return best;
    }
}
