package com.mathworksheet.figuretemplate;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/** 다각형: 정n각형 또는 내각을 정한 볼록 n각형, 내각·외각·변 표시 */
final class PolygonTemplate implements FigureTemplate {

    static final double SIZE = 26;

    @Override
    public String name() {
        return "polygon";
    }

    @Override
    public String description() {
        return "볼록 n각형(n=3~12). interiorAngles를 빼면 정n각형, 넣으면 그 내각(꼭짓점 순서대로, 합은 (n-2)×180)으로 그린다. "
                + "꼭짓점은 왼쪽 아래에서 시작해 시계 반대 방향 순서다(밑변이 가로). 내각·외각·변 표시는 꼭짓점(변) 순서의 목록으로 넣고, "
                + "표시하지 않을 자리는 빈 글자 \"\"로 둔다. 외각은 앞 변(꼭짓점 i-1→i)을 늘인 선과 다음 변 사이의 각이다.";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["n"],"additionalProperties":false,"properties":{
                 "n":{"type":"integer","minimum":3,"maximum":12,"description":"꼭짓점 수(3~12)"},
                 "interiorAngles":{"type":"array","items":{"type":"number","minimum":15,"maximum":175},"description":"그림 모양을 정하는 내각 n개(도, 꼭짓점 순서, 각 15~175, 합은 (n-2)×180). 빼면 정n각형"},
                 "vertexLabels":{"type":"array","items":{"type":"string"},"description":"꼭짓점 이름 n개(예: [\\"A\\",\\"B\\",\\"C\\",\\"D\\",\\"E\\"])"},
                 "interiorLabels":{"type":"array","items":{"type":"string"},"description":"내각 표시 n개(예: [\\"x\\",\\"\\",\\"110°\\",\\"\\",\\"\\"])"},
                 "exteriorLabels":{"type":"array","items":{"type":"string"},"description":"외각 표시 n개. 표시가 있는 꼭짓점에만 늘인 선을 그림"},
                 "sideLabels":{"type":"array","items":{"type":"string"},"description":"변 표시 n개. i번째는 꼭짓점 i→i+1 변"}}}""";
    }

    @Override
    public Set<String> fields() {
        return Set.of("n", "interiorAngles", "vertexLabels", "interiorLabels", "exteriorLabels", "sideLabels");
    }

    @Override
    public Sketch draw(Params p) {
        int n = p.integer("n", 3, 12);
        double[] alpha = new double[n];
        if (p.has("interiorAngles")) {
            List<JsonNode> list = p.numbers("interiorAngles", n);
            double sum = 0;
            for (int i = 0; i < n; i++) {
                alpha[i] = p.number(list.get(i), "interiorAngles", 15, 175);
                sum += alpha[i];
            }
            if (Math.abs(sum - (n - 2) * 180.0) > 1) {
                throw p.fail("내각의 합은 " + (n - 2) * 180 + "이어야 합니다(받은 합 " + Params.fmt(sum) + ")");
            }
        } else {
            java.util.Arrays.fill(alpha, 180.0 * (n - 2) / n);
        }
        List<String> names = p.labels("vertexLabels", n);
        List<String> interior = p.labels("interiorLabels", n);
        List<String> exterior = p.labels("exteriorLabels", n);
        List<String> sides = p.labels("sideLabels", n);

        // 꼭짓점 0에서 오른쪽(밑변)으로 출발해 꼭짓점마다 외각만큼 왼쪽으로 돈다. 마지막 두 변 길이로 닫는다
        double[] heading = new double[n];
        for (int k = 1; k < n; k++) {
            heading[k] = heading[k - 1] + (180 - alpha[k]);
        }
        double[] len = new double[n];
        java.util.Arrays.fill(len, 1);
        double rx = 0, ry = 0;
        for (int k = 0; k < n - 2; k++) {
            rx += Math.cos(Math.toRadians(heading[k]));
            ry += Math.sin(Math.toRadians(heading[k]));
        }
        double c1 = Math.cos(Math.toRadians(heading[n - 2])), s1 = Math.sin(Math.toRadians(heading[n - 2]));
        double c2 = Math.cos(Math.toRadians(heading[n - 1])), s2 = Math.sin(Math.toRadians(heading[n - 1]));
        double det = c1 * s2 - c2 * s1;
        if (Math.abs(det) < 1e-9) {
            throw p.fail("이 내각으로는 다각형을 그릴 수 없습니다");
        }
        len[n - 2] = (-rx * s2 + ry * c2) / det;
        len[n - 1] = (-c1 * ry + s1 * rx) / det;
        if (len[n - 2] < 0.25 || len[n - 1] < 0.25) {
            throw p.fail("이 내각으로는 보기 좋은 다각형을 만들 수 없습니다(변 길이가 너무 짧아짐)");
        }
        double[] xs = new double[n], ys = new double[n];
        for (int k = 1; k < n; k++) {
            xs[k] = xs[k - 1] + len[k - 1] * Math.cos(Math.toRadians(heading[k - 1]));
            ys[k] = ys[k - 1] + len[k - 1] * Math.sin(Math.toRadians(heading[k - 1]));
        }
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (int k = 0; k < n; k++) {
            minX = Math.min(minX, xs[k]);
            maxX = Math.max(maxX, xs[k]);
            minY = Math.min(minY, ys[k]);
            maxY = Math.max(maxY, ys[k]);
        }
        double scale = SIZE / Math.max(maxX - minX, maxY - minY);
        double gx = 0, gy = 0;
        for (int k = 0; k < n; k++) {
            xs[k] *= scale;
            ys[k] *= scale;
            gx += xs[k] / n;
            gy += ys[k] / n;
        }

        Sketch s = new Sketch();
        s.polygon(xs, ys);
        double ext = Math.min(7, SIZE * 0.25);
        for (int k = 0; k < n; k++) {
            int prev = (k + n - 1) % n, next = (k + 1) % n;
            Geometry.angle(s, xs[k], ys[k], xs[prev], ys[prev], xs[next], ys[next], interior.get(k),
                    false, interior.get(k) != null);
            if (exterior.get(k) != null) {
                double h = Math.toRadians(heading[prev]);
                double ex = xs[k] + ext * Math.cos(h), ey = ys[k] + ext * Math.sin(h);
                s.line(xs[k], ys[k], ex, ey);
                Geometry.angle(s, xs[k], ys[k], ex, ey, xs[next], ys[next], exterior.get(k), false, true);
            }
            Geometry.sideLabel(s, sides.get(k), xs[k], ys[k], xs[next], ys[next], gx, gy);
            s.label(names.get(k), xs[k], ys[k], xs[k] - gx, ys[k] - gy, 0.8);
        }
        return s;
    }
}
