package com.mathworksheet.figuretemplate;

import java.util.List;
import java.util.Set;

/** 부채꼴·원: 중심각, 반지름·중심각·호 표시 */
final class SectorTemplate implements FigureTemplate {

    static final double R = 16;

    @Override
    public String name() {
        return "sector";
    }

    @Override
    public String description() {
        return "부채꼴(중심각이 360이면 원). 중심각은 실제 크기에 가깝게 그리고, 반지름·중심각·호 길이 표시 글자를 붙인다. "
                + "표시 글자는 숫자·문자·단위를 그대로 쓴다(예: \"6 cm\", \"x\", \"120°\", \"4π cm\"). 표시하지 않을 칸은 빼면 된다.";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["angle"],"additionalProperties":false,"properties":{
                 "angle":{"type":"number","minimum":5,"maximum":360,"description":"중심각(도). 5 이상 360 이하. 360이면 원(반지름 하나만 그림)"},
                 "radiusLabel":{"type":"string","maxLength":12,"description":"반지름 옆 표시(예: \\"6 cm\\", \\"r\\")"},
                 "angleLabel":{"type":"string","maxLength":12,"description":"중심각 표시(예: \\"120°\\", \\"x°\\"). 원(360)에서는 쓸 수 없음"},
                 "arcLabel":{"type":"string","maxLength":12,"description":"호 바깥 표시(예: \\"4π cm\\")"},
                 "centerLabel":{"type":"string","maxLength":12,"description":"중심 이름(예: \\"O\\")"},
                 "pointLabels":{"type":"array","items":{"type":"string"},"minItems":2,"maxItems":2,"description":"반지름 끝 두 점 이름 [오른쪽, 왼쪽](예: [\\"A\\",\\"B\\"]). 원에서는 첫 점만 씀"},
                 "showAngleMark":{"type":"boolean","description":"중심각 호 표시를 그릴지(기본 true)"}}}""";
    }

    @Override
    public Set<String> fields() {
        return Set.of("angle", "radiusLabel", "angleLabel", "arcLabel", "centerLabel", "pointLabels", "showAngleMark");
    }

    @Override
    public Sketch draw(Params p) {
        double angle = p.number("angle", 5, 360);
        String radius = p.label("radiusLabel");
        String angleLabel = p.label("angleLabel");
        String arc = p.label("arcLabel");
        String center = p.label("centerLabel");
        List<String> points = p.labels("pointLabels", 2);
        boolean mark = p.bool("showAngleMark", true);
        Sketch s = new Sketch();
        s.dot(0, 0, 0.45, true);
        if (angle >= 360) {
            if (angleLabel != null) {
                throw p.fail("원(angle=360)에는 중심각 표시(angleLabel)를 쓸 수 없습니다");
            }
            s.circle(0, 0, R);
            s.line(0, 0, R, 0);
            s.labelDir(radius, R / 2, 0, 90, 0.8);
            s.labelDir(arc, 0, R, 90, 1.0);
            s.labelDir(center, 0, 0, 225, 0.6);
            s.labelDir(points.get(0), R, 0, 0, 0.8);
            return s;
        }
        // 이등분선이 위를 향하게: 오른쪽 반지름(start) → 왼쪽 반지름(end), 반시계
        double start = 90 - angle / 2;
        double end = 90 + angle / 2;
        double ax = R * cos(start), ay = R * sin(start);
        double bx = R * cos(end), by = R * sin(end);
        s.line(0, 0, ax, ay);
        s.line(0, 0, bx, by);
        s.arc(0, 0, R, start, angle, Sketch.LINE);
        double markR = angle < 40 ? 5.5 : 3.5;
        if (mark) {
            s.angleMark(0, 0, start, end, markR);
        }
        double inside = angle < 50 ? markR + 2.5 : markR + 0.6;
        s.labelDir(angleLabel, 0, 0, 90, inside);
        // 반지름 표시: 오른쪽 반지름 가운데에서 부채꼴 바깥쪽(시계 방향 수직)으로
        s.labelDir(radius, ax / 2, ay / 2, start - 90, 0.7);
        s.labelDir(arc, R * cos(90), R * sin(90), 90, 1.0);
        s.labelDir(center, 0, 0, 270, 0.8);
        s.labelDir(points.get(0), ax, ay, start, 0.8);
        s.labelDir(points.get(1), bx, by, end, 0.8);
        return s;
    }

    static double cos(double deg) {
        return Math.cos(Math.toRadians(deg));
    }

    static double sin(double deg) {
        return Math.sin(Math.toRadians(deg));
    }
}
