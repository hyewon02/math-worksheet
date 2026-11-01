package com.mathworksheet.figuretemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/** 수직선: 눈금과 숫자, 이름 붙은 점, 부등식 범위 */
final class NumberLineTemplate implements FigureTemplate {

    private static final Set<String> POINT_FIELDS = Set.of("x", "label", "filled");
    private static final Set<String> RANGE_FIELDS = Set.of("from", "to", "fromClosed", "toClosed");

    @Override
    public String name() {
        return "number_line";
    }

    @Override
    public String description() {
        return "수직선(눈금마다 정수). 점에 이름(A, B, …)을 붙이고, 부등식의 해 같은 범위를 수직선 위에 선으로 나타낼 수 있다"
                + "(끝점이 포함이면 색칠한 점, 포함하지 않으면 빈 점, 한쪽이 끝없이 이어지면 화살표).";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["min","max"],"additionalProperties":false,"properties":{
                 "min":{"type":"integer","minimum":-20,"maximum":19,"description":"왼쪽 끝 눈금(정수)"},
                 "max":{"type":"integer","minimum":-19,"maximum":20,"description":"오른쪽 끝 눈금(정수). max-min은 2~20"},
                 "ticks":{"type":"array","items":{"type":"number"},"description":"숫자를 쓸 눈금(예: [-3, 0, 2]). 빼면 범위가 좁을 때 모든 정수, 넓을 때 2칸마다. 빈 목록이면 숫자 없음"},
                 "points":{"type":"array","maxItems":6,"description":"점 목록. 각 항목 {\\"x\\":위치(min~max, 소수 가능), \\"label\\":\\"A\\"(점 위에 씀), \\"filled\\":true(기본, false면 빈 점)}","items":{"type":"object"}},
                 "ranges":{"type":"array","maxItems":2,"description":"범위 목록(부등식의 해). 각 항목 {\\"from\\":왼쪽 끝 또는 null(왼쪽으로 끝없음), \\"to\\":오른쪽 끝 또는 null, \\"fromClosed\\":true면 끝 포함(●), \\"toClosed\\":…}. 끝은 min~max 안","items":{"type":"object"}}}}""";
    }

    @Override
    public Set<String> fields() {
        return Set.of("min", "max", "ticks", "points", "ranges");
    }

    @Override
    public Sketch draw(Params p) {
        int min = p.integer("min", -20, 19);
        int max = p.integer("max", -19, 20);
        if (max - min < 2 || max - min > 20) {
            throw p.fail("max - min은 2 이상 20 이하여야 합니다");
        }
        double unit = Math.min(5.5, 60.0 / (max - min));
        List<Double> ticks = new ArrayList<>();
        if (p.has("ticks")) {
            for (JsonNode v : p.numberList("ticks", 25)) {
                ticks.add(p.number(v, "ticks", min, max));
            }
        } else {
            int step = unit >= 3.4 ? 1 : 2;
            for (int t = min; t <= max; t++) {
                if (t % step == 0) {
                    ticks.add((double) t);
                }
            }
        }
        Sketch s = new Sketch();
        double left = (min - 0.6) * unit, right = (max + 0.6) * unit;
        s.line(left, 0, right, 0);
        for (int t = min; t <= max; t++) {
            s.thin(t * unit, -0.6, t * unit, 0.6);
        }
        for (double t : ticks) {
            s.smallLabel(Params.fmt(t), t * unit, -0.6, 0, -1, 0.5, CoordinatePlane.TICK_SCALE);
        }
        List<JsonNode> ranges = p.objects("ranges", 0, 2);
        for (int k = 0; k < ranges.size(); k++) {
            Params r = p.child(ranges.get(k), "ranges", RANGE_FIELDS);
            Double from = r.has("from") ? r.number("from", min, max) : null;
            Double to = r.has("to") ? r.number("to", min, max) : null;
            if (from == null && to == null) {
                throw p.fail("범위에는 from이나 to 중 하나는 있어야 합니다");
            }
            if (from != null && to != null && from >= to) {
                throw p.fail("범위의 from은 to보다 작아야 합니다");
            }
            double h = 2.6 + 2.2 * k;
            double x1 = from == null ? left : from * unit;
            double x2 = to == null ? right : to * unit;
            if (from == null) {
                s.arrow(x2, h, x1, h);
            } else if (to == null) {
                s.arrow(x1, h, x2, h);
            } else {
                s.line(x1, h, x2, h);
            }
            if (from != null) {
                s.line(x1, 0, x1, h);
                s.dot(x1, 0, 0.6, r.bool("fromClosed", true));
            }
            if (to != null) {
                s.line(x2, 0, x2, h);
                s.dot(x2, 0, 0.6, r.bool("toClosed", true));
            }
        }
        double labelBase = 1.0 + (ranges.isEmpty() ? 0 : 2.6 + 2.2 * ranges.size() - 1.0);
        for (JsonNode node : p.objects("points", 0, 6)) {
            Params pt = p.child(node, "points", POINT_FIELDS);
            double x = pt.number("x", min, max);
            s.dot(x * unit, 0, 0.6, pt.bool("filled", true));
            s.label(pt.label("label"), x * unit, ranges.isEmpty() ? 0 : labelBase, 0, 1, ranges.isEmpty() ? 0.9 : 0.3);
        }
        return s;
    }
}
