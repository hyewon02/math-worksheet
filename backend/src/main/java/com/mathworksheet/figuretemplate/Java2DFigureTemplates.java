package com.mathworksheet.figuretemplate;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 그림 틀을 Java2D로 그린다(설계서 9장의 "SVG → PNG" 대신 바로 600dpi PNG. 외부 라이브러리·통신 없음, 5단계 결정).
 * 첫 틀 목록(중1 우선): 부채꼴·원, 원 안 부채꼴 여러 개, 삼각형, 평행선과 각, 다각형, 좌표평면 위 직선, 좌표평면 위 포물선, 수직선.
 */
@Component
public class Java2DFigureTemplates implements FigureTemplates {

    private final Map<String, FigureTemplate> templates = new LinkedHashMap<>();

    public Java2DFigureTemplates() {
        for (FigureTemplate t : List.of(new SectorTemplate(), new CircleSectorsTemplate(), new TriangleTemplate(), new ParallelLinesTemplate(),
                new PolygonTemplate(), new CoordinateLineTemplate(), new ParabolaTemplate(), new NumberLineTemplate())) {
            templates.put(t.name(), t);
        }
    }

    @Override
    public List<Spec> catalog() {
        return templates.values().stream().map(t -> new Spec(t.name(), t.description(), t.schema())).toList();
    }

    @Override
    public Rendered render(String name, JsonNode params, Path outPng) {
        FigureTemplate t = templates.get(name);
        if (t == null) {
            throw new IllegalArgumentException("모르는 그림 틀입니다: " + name + "(있는 틀: " + String.join(", ", templates.keySet()) + ")");
        }
        Sketch sketch = t.draw(new Params(name, params, t.fields()));
        return sketch.render(outPng);
    }
}
