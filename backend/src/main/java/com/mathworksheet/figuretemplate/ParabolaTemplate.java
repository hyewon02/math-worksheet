package com.mathworksheet.figuretemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/** 좌표평면 위 포물선 y = a(x - p)² + q 1~2개와 점 */
final class ParabolaTemplate implements FigureTemplate {

    private static final Set<String> CURVE_FIELDS = Set.of("a", "p", "q", "label", "vertexLabel", "axis");

    @Override
    public String name() {
        return "coordinate_parabola";
    }

    @Override
    public String description() {
        return "좌표평면 위의 포물선(이차함수 그래프) 1~2개. 각 포물선은 y = a(x - p)² + q로 정한다(꼭짓점 (p, q)). "
                + "보이는 범위 밖은 잘라 그린다. 꼭짓점 표시, 축(x = p 점선), 점을 넣을 수 있다.";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["parabolas"],"additionalProperties":false,"properties":{
                 "parabolas":{"type":"array","minItems":1,"maxItems":2,"description":"포물선 목록. 각 항목 {\\"a\\":0이 아닌 수(-10~10, 절댓값 0.05 이상), \\"p\\":꼭짓점 x좌표, \\"q\\":꼭짓점 y좌표, \\"label\\":\\"y=x²-2\\", \\"vertexLabel\\":\\"꼭짓점에 찍을 이름(예: A)\\", \\"axis\\":true(축 x=p를 점선으로)}. 꼭짓점은 보이는 범위 안","items":{"type":"object"}},
                """ + CoordinatePlane.SCHEMA_PART + "}}";
    }

    @Override
    public Set<String> fields() {
        Set<String> f = new HashSet<>(CoordinatePlane.FIELDS);
        f.add("parabolas");
        return f;
    }

    @Override
    public Sketch draw(Params p) {
        CoordinatePlane plane = new CoordinatePlane(p);
        List<JsonNode> curves = p.objects("parabolas", 1, 2);
        Sketch s = new Sketch();
        plane.drawAxes(s);
        for (JsonNode node : curves) {
            Params c = p.child(node, "parabolas", CURVE_FIELDS);
            double a = c.number("a", -10, 10);
            if (Math.abs(a) < 0.05) {
                throw p.fail("a는 0이 아니고 절댓값이 0.05 이상이어야 합니다(받은 값 " + Params.fmt(a) + ")");
            }
            double vx = c.number("p", plane.xMin, plane.xMax);
            double vy = c.number("q", plane.yMin, plane.yMax);
            if (c.bool("axis", false)) {
                s.dashed(plane.mx(vx), plane.my(plane.yMin), plane.mx(vx), plane.my(plane.yMax));
            }
            double[] end = plane.drawCurve(s, x -> a * (x - vx) * (x - vx) + vy, plane.xMin - 0.3, plane.xMax + 0.3);
            if (end == null) {
                throw p.fail("포물선이 보이는 범위를 지나지 않습니다");
            }
            // 이름은 오른쪽 가지 끝 바깥쪽
            s.label(c.label("label"), plane.mx(end[0]), plane.my(end[1]), 1, a > 0 ? 0.2 : -0.2, 0.5);
            String vertex = c.label("vertexLabel");
            if (vertex != null) {
                s.dot(plane.mx(vx), plane.my(vy), 0.55, true);
                s.label(vertex, plane.mx(vx), plane.my(vy), 0.4, a > 0 ? -1 : 1, 0.5);
            }
        }
        plane.drawPoints(s);
        return s;
    }
}
