package com.mathworksheet.figuretemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 원 하나와 반지름으로 나뉜 부채꼴 2~4개(중1 "원과 부채꼴"의 가장 흔한 그림). 부채꼴마다 중심각 표시, 호 바깥쪽 양끝 화살표 호와
 * 호 길이 표시, 부채꼴 안 넓이 표시를 붙인다. 글꼴·선 굵기·반지름은 {@link SectorTemplate}과 같다.
 */
final class CircleSectorsTemplate implements FigureTemplate {

    static final double R = SectorTemplate.R;
    /** 호 길이 치수선(화살표 호)의 반지름과 양끝 보조선 범위 */
    static final double DIM_R = R + 3.2;
    static final double EXT_IN = R + 1.0;
    static final double EXT_OUT = R + 4.6;

    /** 이보다 좁은 부채꼴은 중심각 표시와 넓이 표시가 겹친다(실제 변형에서 30° 부채꼴의 "x°"와 "9 cm²"가 겹침) */
    static final double NARROW_FOR_TWO_LABELS = 70;
    private static final Set<String> SECTOR_FIELDS =Set.of("angle", "start", "angleLabel", "arcLabel", "areaLabel", "pointLabels");

    @Override
    public String name() {
        return "circle_sectors";
    }

    @Override
    public String description() {
        return "원 O 하나에 반지름 선으로 나뉜 부채꼴 2~4개를 그린다(\"한 원에서 중심각의 크기와 호의 길이·넓이는 정비례\" 문제의 그림). "
                + "각 부채꼴은 중심각(실제 각도로 그림)과 표시 글자를 받는다: 중심각 표시(중심 가까이, 예 \"100°\", \"x°\"), "
                + "호 길이 표시(원 바깥쪽에 양끝 화살표가 달린 호와 함께, 예 \"6 cm\", \"x cm\"), 넓이 표시(부채꼴 안, 예 \"12 cm²\"). "
                + "각도는 수학 방향(0°=오른쪽, 90°=위, 시계 반대 방향)이다. 부채꼴 위치(start)를 빼면 첫 부채꼴의 가운데가 오른쪽(0°)에 오고, "
                + "나머지는 시계 반대 방향 순서로 남는 각을 똑같이 나눈 간격을 두고 놓인다(중심각 합이 360이면 빈틈없이 이어짐). "
                + "예: 50°와 100° 두 부채꼴이면 50°는 오른쪽, 100°는 왼쪽에 마주 보게 놓인다. 부채꼴끼리 겹치면 안 된다.";
    }

    @Override
    public String schema() {
        return """
                {"type":"object","required":["sectors"],"additionalProperties":false,"properties":{
                 "sectors":{"type":"array","minItems":2,"maxItems":4,"description":"부채꼴 목록(2~4개, 중심각 합 360 이하, 서로 겹치지 않음)","items":{"type":"object","required":["angle"],"additionalProperties":false,"properties":{
                   "angle":{"type":"number","minimum":10,"maximum":350,"description":"중심각(도, 10 이상 350 이하). 그림은 이 각도로 그린다"},
                   "start":{"type":"number","minimum":-360,"maximum":360,"description":"부채꼴이 시작하는 반지름의 방향(도, 0=오른쪽, 90=위, 시계 반대 방향으로 angle만큼 펼침). 빼면 자동 배치. 한 부채꼴에 넣으면 모든 부채꼴에 넣어야 함"},
                   "angleLabel":{"type":"string","maxLength":12,"description":"중심각 표시(예: \\"100°\\", \\"x°\\"). 넣으면 중심에 각 표시 호도 그림"},
                   "arcLabel":{"type":"string","maxLength":12,"description":"호 길이 표시(예: \\"6 cm\\", \\"x cm\\", \\"4π cm\\"). 원 바깥 화살표 호 가운데에 씀"},
                   "areaLabel":{"type":"string","maxLength":12,"description":"부채꼴 넓이 표시(예: \\"12 cm²\\", \\"S\\"). 부채꼴 안에 씀"},
                   "pointLabels":{"type":"array","items":{"type":"string"},"minItems":2,"maxItems":2,"description":"이 부채꼴 호의 양 끝 점 이름 [시작 쪽, 끝 쪽](예: [\\"A\\",\\"B\\"]). 표시하지 않을 점은 \\"\\""}}}},
                 "centerLabel":{"type":"string","maxLength":12,"description":"중심 이름(기본 \\"O\\", 숨기려면 \\"\\")"},
                 "radiusLabel":{"type":"string","maxLength":12,"description":"반지름 표시(예: \\"5 cm\\"). 첫 부채꼴의 시작 반지름 옆에 씀"}}}""";
    }

    @Override
    public Set<String> fields() {
        return Set.of("sectors", "centerLabel", "radiusLabel");
    }

    private record Sector(double start, double angle, String angleLabel, String arcLabel, String areaLabel,
                          List<String> points) {
        double end() {
            return start + angle;
        }

        double bisector() {
            return start + angle / 2;
        }
    }

    @Override
    public Sketch draw(Params p) {
        List<JsonNode> nodes = p.objects("sectors", 2, 4);
        List<Params> items = new ArrayList<>();
        for (JsonNode n : nodes) {
            items.add(p.child(n, "sectors", SECTOR_FIELDS));
        }
        double sum = 0;
        int withStart = 0;
        for (Params it : items) {
            sum += it.number("angle", 10, 350);
            if (it.has("start")) {
                withStart++;
            }
        }
        if (sum > 360 + 1e-9) {
            throw p.fail("중심각의 합은 360 이하여야 합니다(받은 합 " + Params.fmt(sum) + ")");
        }
        if (withStart != 0 && withStart != items.size()) {
            throw p.fail("start는 모든 부채꼴에 넣거나 모두 빼야 합니다");
        }
        // 자동 배치: 첫 부채꼴 가운데가 0°, 시계 반대 방향으로 같은 간격
        double gap = (360 - sum) / items.size();
        double cursor = -items.get(0).number("angle", 10, 350) / 2;
        List<Sector> sectors = new ArrayList<>();
        for (Params it : items) {
            double angle = it.number("angle", 10, 350);
            double start = withStart > 0 ? it.number("start", -360, 360) : cursor;
            cursor += angle + gap;
            sectors.add(new Sector(Sketch.normalize(start), angle, it.label("angleLabel"), it.label("arcLabel"),
                    it.label("areaLabel"), it.labels("pointLabels", 2)));
        }
        checkOverlap(p, sectors);
        String center = p.has("centerLabel") ? p.label("centerLabel") : "O";
        String radius = p.label("radiusLabel");

        Sketch s = new Sketch();
        s.circle(0, 0, R);
        s.dot(0, 0, 0.45, true);
        List<Double> radii = new ArrayList<>();
        for (Sector sec : sectors) {
            addRadius(radii, sec.start());
            addRadius(radii, sec.end());
        }
        for (double a : radii) {
            s.line(0, 0, R * cos(a), R * sin(a));
        }
        for (Sector sec : sectors) {
            if (sec.angleLabel() != null) {
                double markR = sec.angle() < 40 ? 5.0 : 3.2;
                s.angleMark(0, 0, sec.start(), sec.end(), markR);
                s.labelDir(sec.angleLabel(), 0, 0, sec.bisector(), markR + (sec.angle() < 50 ? 2.2 : 0.6));
            }
            if (sec.areaLabel() != null) {
                if (sec.angleLabel() != null && sec.angle() < NARROW_FOR_TWO_LABELS) {
                    // 좁은 부채꼴에는 중심각과 넓이가 함께 들어가지 않는다: 넓이는 원 바깥에 쓰고 짧은 선으로 잇는다
                    if (sec.arcLabel() != null) {
                        throw new IllegalArgumentException("중심각이 " + NARROW_FOR_TWO_LABELS
                                + "° 보다 작은 부채꼴에는 중심각·호·넓이 표시를 함께 쓸 수 없습니다. 각을 키우거나 표시를 줄여 주세요.");
                    }
                    double dir = sec.bisector();
                    s.thin(R * 0.82 * cos(dir), R * 0.82 * sin(dir), R * 1.06 * cos(dir), R * 1.06 * sin(dir));
                    s.labelDir(sec.areaLabel(), R * 1.06 * cos(dir), R * 1.06 * sin(dir), dir, 0.5);
                } else {
                    // 중심각 표시와 같은 이등분선 위면 겹치므로 시계 반대 방향으로 비켜 놓는다
                    double dir = sec.angleLabel() != null ? sec.bisector() + sec.angle() * 0.22 : sec.bisector();
                    double dist = sec.angleLabel() != null ? R * 0.66 : R * 0.6;
                    s.text(sec.areaLabel(), dist * cos(dir), dist * sin(dir));
                }
            }
            if (sec.arcLabel() != null) {
                arcDimension(s, sec);
            }
            // 호 치수선의 보조선과 겹치지 않게, 치수선이 있으면 점 이름을 부채꼴 바깥쪽으로 비스듬히
            double turn = sec.arcLabel() != null ? 50 : 0;
            s.labelDir(sec.points().get(0), R * cos(sec.start()), R * sin(sec.start()), sec.start() - turn, 0.8);
            s.labelDir(sec.points().get(1), R * cos(sec.end()), R * sin(sec.end()), sec.end() + turn, 0.8);
        }
        if (radius != null) {
            double a = sectors.get(0).start();
            s.labelDir(radius, R / 2 * cos(a), R / 2 * sin(a), a - 90, 0.7);
        }
        // 중심 이름: 부채꼴이 없는 쪽(가장 넓은 빈 각의 가운데), 빈 곳이 없으면 아래
        s.labelDir(center, 0, 0, freeDirection(sectors), 0.8);
        return s;
    }

    /** 호 바깥 치수선: 양끝 보조선 + 양끝 화살표 호, 글자는 호 가운데에 두고 그 자리의 호를 비운다 */
    private static void arcDimension(Sketch s, Sector sec) {
        double a1 = sec.start(), a2 = sec.end();
        s.thin(EXT_IN * cos(a1), EXT_IN * sin(a1), EXT_OUT * cos(a1), EXT_OUT * sin(a1));
        s.thin(EXT_IN * cos(a2), EXT_IN * sin(a2), EXT_OUT * cos(a2), EXT_OUT * sin(a2));
        double[] size = s.size(sec.arcLabel());
        double mid = sec.bisector();
        // 글자 상자의 반지름 방향·접선 방향 반폭
        double radial = Math.abs(cos(mid)) * size[0] / 2 + Math.abs(sin(mid)) * size[1] / 2;
        double tangential = Math.abs(sin(mid)) * size[0] / 2 + Math.abs(cos(mid)) * size[1] / 2;
        double halfGap = Math.toDegrees((tangential + 0.6) / DIM_R);
        if (sec.angle() - 2 * halfGap >= 12) {
            // 글자는 호 가운데. 상자가 원에 닿지 않게 필요하면 바깥으로 민다
            double rc = Math.max(DIM_R, R + 0.6 + radial);
            s.arc(0, 0, DIM_R, a1, mid - halfGap - a1, Sketch.THIN);
            s.arc(0, 0, DIM_R, mid + halfGap, a2 - mid - halfGap, Sketch.THIN);
            s.text(sec.arcLabel(), rc * cos(mid), rc * sin(mid));
        } else {
            // 좁은 부채꼴: 호는 끊지 않고 글자는 바깥에
            s.arc(0, 0, DIM_R, a1, sec.angle(), Sketch.THIN);
            s.labelDir(sec.arcLabel(), DIM_R * cos(mid), DIM_R * sin(mid), mid, 0.6);
        }
        // 화살촉: 끝점에서 호의 접선 방향(시작 쪽은 시계 방향, 끝 쪽은 시계 반대 방향)
        s.head(DIM_R * cos(a1), DIM_R * sin(a1), Math.toRadians(a1 - 90), 1.4);
        s.head(DIM_R * cos(a2), DIM_R * sin(a2), Math.toRadians(a2 + 90), 1.4);
    }

    private static void checkOverlap(Params p, List<Sector> sectors) {
        for (int i = 0; i < sectors.size(); i++) {
            for (int j = i + 1; j < sectors.size(); j++) {
                Sector a = sectors.get(i), b = sectors.get(j);
                double d = Sketch.normalize(b.start() - a.start());   // a 시작에서 b 시작까지 시계 반대 방향
                boolean overlap = d < a.angle() - 1e-6 || 360 - d < b.angle() - 1e-6;
                if (overlap) {
                    throw p.fail((i + 1) + "번째와 " + (j + 1) + "번째 부채꼴이 겹칩니다(start와 angle을 확인)");
                }
            }
        }
    }

    private static void addRadius(List<Double> radii, double angle) {
        double a = Sketch.normalize(angle);
        for (double r : radii) {
            double d = Math.abs(Sketch.normalize(a - r + 180) - 180);
            if (d < 0.01) {
                return;
            }
        }
        radii.add(a);
    }

    private static double freeDirection(List<Sector> sectors) {
        List<double[]> spans = new ArrayList<>();
        for (Sector s : sectors) {
            spans.add(new double[] {s.start(), s.angle()});
        }
        spans.sort((x, y) -> Double.compare(x[0], y[0]));
        double best = -1, dir = 270;
        for (int i = 0; i < spans.size(); i++) {
            double end = spans.get(i)[0] + spans.get(i)[1];
            double next = spans.get((i + 1) % spans.size())[0];
            double free = Sketch.normalize(next - end);
            if (free > 360 - 1e-6) {
                free = 0;
            }
            if (free > best && free >= 20) {
                best = free;
                dir = end + free / 2;
            }
        }
        if (best < 0) {
            // 빈틈이 없으면(합 360) 아래쪽에 가장 가까운 부채꼴의 가운데 방향
            double bestDist = 999;
            for (Sector s : sectors) {
                double d = Math.abs(Sketch.normalize(s.bisector() - 270 + 180) - 180);
                if (d < bestDist) {
                    bestDist = d;
                    dir = s.bisector();
                }
            }
        }
        return dir;
    }

    private static double cos(double deg) {
        return Math.cos(Math.toRadians(deg));
    }

    private static double sin(double deg) {
        return Math.sin(Math.toRadians(deg));
    }
}
