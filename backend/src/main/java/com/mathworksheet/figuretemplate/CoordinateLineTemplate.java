package com.mathworksheet.figuretemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/** 좌표평면 위 직선(일차함수 그래프) 1~3개와 점 */
final class CoordinateLineTemplate implements FigureTemplate {

    private static final Set<String> LINE_FIELDS = Set.of("slope", "intercept", "x", "label");

    @Override
    public String name() {
        return "coordinate_line";
    }

    @Override
    public String description() {
        return "좌표평면(x축, y축, 원점 O, 눈금) 위의 직선 1~3개. 직선은 y = slope·x + intercept 또는 세로선 x = 값으로 정한다. "
                + "보이는 범위 밖은 잘라 그린다. 점(교점, 절편 등)을 이름과 함께 찍을 수 있다.";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["lines"],"additionalProperties":false,"properties":{
                 "lines":{"type":"array","minItems":1,"maxItems":3,"description":"직선 목록. 각 항목 {\\"slope\\":기울기(-20~20), \\"intercept\\":y절편(-50~50), \\"label\\":\\"y=2x-1\\"} 또는 세로선 {\\"x\\":값, \\"label\\":\\"x=2\\"}. label은 12자까지(빼도 됨)","items":{"type":"object"}},
                """ + CoordinatePlane.SCHEMA_PART + "}}";
    }

    @Override
    public Set<String> fields() {
        Set<String> f = new HashSet<>(CoordinatePlane.FIELDS);
        f.add("lines");
        return f;
    }

    @Override
    public Sketch draw(Params p) {
        CoordinatePlane plane = new CoordinatePlane(p);
        List<JsonNode> lines = p.objects("lines", 1, 3);
        Sketch s = new Sketch();
        plane.drawAxes(s);
        for (JsonNode node : lines) {
            Params line = p.child(node, "lines", LINE_FIELDS);
            String label = line.label("label");
            if (line.has("x")) {
                if (line.has("slope") || line.has("intercept")) {
                    throw p.fail("세로선(x)에는 slope·intercept를 함께 쓸 수 없습니다");
                }
                double x = line.number("x", plane.xMin, plane.xMax);
                double top = plane.my(plane.yMax + 0.3);
                s.line(plane.mx(x), plane.my(plane.yMin - 0.3), plane.mx(x), top);
                s.label(label, plane.mx(x), top, 1, -0.3, 0.5);
                continue;
            }
            double m = line.number("slope", -20, 20);
            double b = line.number("intercept", -50, 50);
            double[] end = plane.drawCurve(s, x -> m * x + b, plane.xMin - 0.3, plane.xMax + 0.3);
            if (end == null) {
                throw p.fail("직선 y=" + Params.fmt(m) + "x+" + Params.fmt(b) + "이 보이는 범위를 지나지 않습니다");
            }
            // 위쪽 끝(기울기가 음수면 왼쪽 위 끝)에 이름
            double ex = m >= 0 ? end[0] : firstVisibleX(plane, m, b);
            double ey = m * ex + b;
            s.label(label, plane.mx(ex), plane.my(ey), m >= 0 ? 0.6 : -0.6, 1, 0.5);
        }
        plane.drawPoints(s);
        return s;
    }

    private static double firstVisibleX(CoordinatePlane plane, double m, double b) {
        double lo = plane.yMin - 0.3, hi = plane.yMax + 0.3;
        for (int i = 0; i <= 600; i++) {
            double x = plane.xMin - 0.3 + (plane.xMax - plane.xMin + 0.6) * i / 600;
            double y = m * x + b;
            if (y >= lo && y <= hi) {
                return x;
            }
        }
        return plane.xMin;
    }
}
