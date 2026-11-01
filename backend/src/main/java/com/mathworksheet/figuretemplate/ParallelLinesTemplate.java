package com.mathworksheet.figuretemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 평행선과 각: 가로 평행선 두 개와 가로지르는 직선 하나, 교점마다 네 각 중 원하는 각에 표시 */
final class ParallelLinesTemplate implements FigureTemplate {

    static final double GAP = 11;
    static final double EXTRA = 8;

    private static final Set<String> ANGLE_KEYS = Set.of("P1", "P2", "P3", "P4", "Q1", "Q2", "Q3", "Q4");

    @Override
    public String name() {
        return "parallel_lines";
    }

    @Override
    public String description() {
        return "평행한 두 가로 직선(위 l, 아래 m)과 이를 가로지르는 직선 하나. 위 교점이 P, 아래 교점이 Q이다. "
                + "angle은 가로지르는 직선이 오른쪽 가로선과 이루는 각(교점의 오른쪽 위 각)이다. "
                + "각 위치 이름: 교점마다 1=오른쪽 위, 2=왼쪽 위, 3=왼쪽 아래, 4=오른쪽 아래(P1=angle, P2=180-angle, P3=angle, P4=180-angle, Q도 같음). "
                + "동위각은 P1과 Q1, 엇각은 P3과 Q1처럼 고른다. 표시가 있는 각에만 호를 그린다.";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["angle"],"additionalProperties":false,"properties":{
                 "angle":{"type":"number","minimum":15,"maximum":165,"description":"가로지르는 직선과 가로선이 이루는 오른쪽 위 각(도). 15 이상 165 이하"},
                 "angleLabels":{"type":"object","description":"각 표시. 키 P1~P4(위 교점), Q1~Q4(아래 교점), 1=오른쪽 위 2=왼쪽 위 3=왼쪽 아래 4=오른쪽 아래(예: {\\"P1\\":\\"55°\\", \\"Q3\\":\\"x\\"})"},
                 "lineLabels":{"type":"array","items":{"type":"string"},"minItems":2,"maxItems":2,"description":"두 평행선 이름 [위, 아래](예: [\\"l\\",\\"m\\"]). 오른쪽 끝에 씀"},
                 "pointLabels":{"type":"array","items":{"type":"string"},"minItems":2,"maxItems":2,"description":"교점 이름 [위 교점, 아래 교점](예: [\\"P\\",\\"Q\\"])"},
                 "parallelMarks":{"type":"boolean","description":"평행 표시(>)를 그릴지(기본 true)"}}}""";
    }

    @Override
    public Set<String> fields() {
        return Set.of("angle", "angleLabels", "lineLabels", "pointLabels", "parallelMarks");
    }

    @Override
    public Sketch draw(Params p) {
        double angle = p.number("angle", 15, 165);
        Map<String, String> labels = p.labelMap("angleLabels", ANGLE_KEYS);
        List<String> lines = p.labels("lineLabels", 2);
        List<String> points = p.labels("pointLabels", 2);
        boolean marks = p.bool("parallelMarks", true);

        double ux = Math.cos(Math.toRadians(angle)), uy = Math.sin(Math.toRadians(angle));
        double qx = 0, qy = 0;
        double px = GAP / Math.tan(Math.toRadians(angle)), py = GAP;
        double t = 7 / uy;   // 가로선 밖으로 세로 7mm만큼 더
        double sx = qx - t * ux, sy = qy - t * uy;
        double ex = px + t * ux, ey = py + t * uy;
        double left = Math.min(Math.min(sx, ex), Math.min(qx, px)) - EXTRA;
        double right = Math.max(Math.max(sx, ex), Math.max(qx, px)) + EXTRA;

        Sketch s = new Sketch();
        s.line(left, py, right, py);
        s.line(left, qy, right, qy);
        s.line(sx, sy, ex, ey);
        if (marks) {
            double mx = left + 3.5;
            for (double y : new double[] {py, qy}) {
                s.thin(mx - 0.9, y + 0.8, mx, y);
                s.thin(mx, y, mx - 0.9, y - 0.8);
            }
        }
        corner(s, px, py, angle, labels, "P");
        corner(s, qx, qy, angle, labels, "Q");
        s.labelDir(lines.get(0), right, py, 0, 0.8);
        s.labelDir(lines.get(1), right, qy, 0, 0.8);
        // 교점 이름: 각 표시가 없는 칸(4 → 2 → 3 → 1 순서)의 이등분선 쪽에
        // 좁은 칸(90° 미만)은 글자가 두 선에 닿지 않게 더 띄운다
        double gap = Math.min(angle, 180 - angle) < 70 ? 2.0 : 1.0;
        s.labelDir(points.get(0), px, py, freeCorner(labels, "P", angle), gap);
        s.labelDir(points.get(1), qx, qy, freeCorner(labels, "Q", angle), gap);
        return s;
    }

    private static double freeCorner(Map<String, String> labels, String name, double angle) {
        double[] dirs = {0, angle, 180, angle + 180, 360};
        for (int k : new int[] {4, 2, 3, 1}) {
            if (!labels.containsKey(name + k)) {
                return (dirs[k - 1] + dirs[k]) / 2;
            }
        }
        return angle / 2 + 270;
    }

    private static void corner(Sketch s, double x, double y, double angle, Map<String, String> labels, String name) {
        double[] dirs = {0, angle, 180, angle + 180, 360};
        for (int k = 1; k <= 4; k++) {
            String label = labels.get(name + k);
            if (label == null) {
                continue;
            }
            double a1 = dirs[k - 1], a2 = dirs[k];
            Geometry.angle(s, x, y, x + Math.cos(Math.toRadians(a1)), y + Math.sin(Math.toRadians(a1)),
                    x + Math.cos(Math.toRadians(a2)), y + Math.sin(Math.toRadians(a2)), label, false, true);
        }
    }
}
