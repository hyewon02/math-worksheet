package com.mathworksheet.figuretemplate;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** 삼각형: 모양은 두 각(B, C) 또는 세 변 길이로 정하고, 변 길이·각 표시는 일부만 붙일 수 있다 */
final class TriangleTemplate implements FigureTemplate {

    static final double SIZE = 26;

    @Override
    public String name() {
        return "triangle";
    }

    @Override
    public String description() {
        return "삼각형 ABC(밑변 BC가 가로, A가 위). 모양은 angleB·angleC(도) 또는 sides(세 변의 실제 길이 비) 중 하나로 정한다. "
                + "각은 실제 크기에 가깝게 그리고, 90°인 각에는 직각 표시가 자동으로 붙는다. 변·각 표시 글자는 필요한 것만 넣는다"
                + "(예: sideLabels {\"BC\":\"8 cm\"}, angleLabels {\"A\":\"x\", \"B\":\"50°\"}).";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","additionalProperties":false,"properties":{
                 "angleB":{"type":"number","minimum":5,"maximum":170,"description":"각 B의 크기(도). angleC와 함께 쓰고, angleB+angleC는 175 이하"},
                 "angleC":{"type":"number","minimum":5,"maximum":170,"description":"각 C의 크기(도)"},
                 "sides":{"type":"object","description":"angleB·angleC 대신 세 변 길이(양수, 삼각형이 되어야 함)로 모양을 정할 때","properties":{"AB":{"type":"number"},"BC":{"type":"number"},"CA":{"type":"number"}}},
                 "vertexLabels":{"type":"array","items":{"type":"string"},"minItems":3,"maxItems":3,"description":"꼭짓점 이름 [A자리, B자리, C자리]. 기본 [\\"A\\",\\"B\\",\\"C\\"], 숨기려면 \\"\\""},
                 "sideLabels":{"type":"object","description":"변 바깥 표시. 키 AB, BC, CA(예: {\\"AB\\":\\"5 cm\\"})"},
                 "angleLabels":{"type":"object","description":"각 안쪽 표시. 키 A, B, C(예: {\\"A\\":\\"x\\", \\"C\\":\\"65°\\"}). 표시가 있는 각에만 호를 그림"}}}""";
    }

    @Override
    public Set<String> fields() {
        return Set.of("angleB", "angleC", "sides", "vertexLabels", "sideLabels", "angleLabels");
    }

    @Override
    public Sketch draw(Params p) {
        double b;
        double c;
        if (p.has("sides")) {
            if (p.has("angleB") || p.has("angleC")) {
                throw p.fail("sides와 angleB·angleC는 함께 쓸 수 없습니다");
            }
            double[] len = sides(p);
            double ab = len[0], bc = len[1], ca = len[2];
            b = Math.toDegrees(Math.acos(clamp((ab * ab + bc * bc - ca * ca) / (2 * ab * bc))));
            c = Math.toDegrees(Math.acos(clamp((ca * ca + bc * bc - ab * ab) / (2 * ca * bc))));
            if (b < 5 || c < 5 || 180 - b - c < 5) {
                throw p.fail("세 변으로 만든 삼각형이 너무 납작합니다(한 각이 5° 미만)");
            }
        } else {
            b = p.number("angleB", 5, 170);
            c = p.number("angleC", 5, 170);
            if (b + c > 175) {
                throw p.fail("angleB + angleC는 175 이하여야 합니다(각 A가 5° 이상)");
            }
        }
        double a = 180 - b - c;
        List<String> names = p.has("vertexLabels") ? p.labels("vertexLabels", 3) : List.of("A", "B", "C");
        Map<String, String> sideLabels = p.labelMap("sideLabels", Set.of("AB", "BC", "CA"));
        Map<String, String> angleLabels = p.labelMap("angleLabels", Set.of("A", "B", "C"));

        // BC = 1에서 A 위치, 그다음 큰 쪽이 SIZE가 되게 늘린다
        double abLen = Math.sin(Math.toRadians(c)) / Math.sin(Math.toRadians(a));
        double ax = abLen * Math.cos(Math.toRadians(b));
        double ay = abLen * Math.sin(Math.toRadians(b));
        double minX = Math.min(0, ax), maxX = Math.max(1, ax);
        double scale = SIZE / Math.max(maxX - minX, ay);
        ax *= scale;
        ay *= scale;
        double bx = 0, by = 0, cx = scale, cy = 0;
        double gx = (ax + bx + cx) / 3, gy = (ay + by + cy) / 3;

        Sketch s = new Sketch();
        s.polygon(new double[] {ax, bx, cx}, new double[] {ay, by, cy});
        Geometry.angle(s, ax, ay, bx, by, cx, cy, angleLabels.get("A"), near90(a), angleLabels.containsKey("A"));
        Geometry.angle(s, bx, by, ax, ay, cx, cy, angleLabels.get("B"), near90(b), angleLabels.containsKey("B"));
        Geometry.angle(s, cx, cy, ax, ay, bx, by, angleLabels.get("C"), near90(c), angleLabels.containsKey("C"));
        Geometry.sideLabel(s, sideLabels.get("AB"), ax, ay, bx, by, gx, gy);
        Geometry.sideLabel(s, sideLabels.get("BC"), bx, by, cx, cy, gx, gy);
        Geometry.sideLabel(s, sideLabels.get("CA"), cx, cy, ax, ay, gx, gy);
        s.label(names.get(0), ax, ay, ax - gx, ay - gy, 0.8);
        s.label(names.get(1), bx, by, bx - gx, by - gy, 0.8);
        s.label(names.get(2), cx, cy, cx - gx, cy - gy, 0.8);
        return s;
    }

    /** [AB, BC, CA] */
    private static double[] sides(Params p) {
        Params sides = p.childOf("sides", Set.of("AB", "BC", "CA"));
        double ab = sides.number("AB", 0.01, 10000);
        double bc = sides.number("BC", 0.01, 10000);
        double ca = sides.number("CA", 0.01, 10000);
        if (ab + bc <= ca || bc + ca <= ab || ca + ab <= bc) {
            throw p.fail("세 변 길이로 삼각형을 만들 수 없습니다(두 변의 합이 나머지 한 변보다 커야 함)");
        }
        return new double[] {ab, bc, ca};
    }

    private static boolean near90(double deg) {
        return Math.abs(deg - 90) < 0.5;
    }

    private static double clamp(double v) {
        return Math.max(-1, Math.min(1, v));
    }
}
