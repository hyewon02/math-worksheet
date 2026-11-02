package com.mathworksheet.figuretemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 그림 틀(설계서 9장 "그림 틀 규칙"): 틀마다 예시가 600dpi 회색조 PNG로 그려지고 단 너비 안에 들어가며,
 * 범위를 벗어난 값·모르는 칸은 IllegalArgumentException(호출 쪽이 "변형 실패"로 처리)이다.
 */
class FigureTemplatesTest {

    @TempDir
    Path dir;

    final FigureTemplates templates = new Java2DFigureTemplates();
    final ObjectMapper json = new ObjectMapper();

    @Test
    void 틀_목록_여덟_개가_있고_설명과_스키마는_한국어_JSON이다() throws Exception {
        assertThat(templates.catalog()).extracting(FigureTemplates.Spec::name).containsExactly(
                "sector", "circle_sectors", "triangle", "parallel_lines", "polygon", "coordinate_line", "coordinate_parabola", "number_line");
        for (FigureTemplates.Spec spec : templates.catalog()) {
            JsonNode schema = json.readTree(spec.paramsJsonSchema());
            assertThat(schema.path("type").asText()).as(spec.name()).isEqualTo("object");
            assertThat(schema.path("properties").size()).as(spec.name()).isPositive();
            schema.path("properties").forEach(p ->
                    assertThat(p.path("description").asText()).as(spec.name()).matches(".*[가-힣].*"));
            assertThat(spec.description()).matches(".*[가-힣].*");
        }
    }

    @Test
    void 틀마다_예시가_그려지고_예시는_틀마다_두_개_이상이다() throws Exception {
        Set<String> names = templates.catalog().stream().map(FigureTemplates.Spec::name).collect(Collectors.toSet());
        assertThat(FigureTemplateExamples.all().stream().collect(Collectors.groupingBy(
                FigureTemplateExamples.Example::template, Collectors.counting())))
                .containsOnlyKeys(names).allSatisfy((name, count) -> assertThat(count).as(name).isGreaterThanOrEqualTo(2));
        int i = 0;
        for (FigureTemplateExamples.Example e : FigureTemplateExamples.all()) {
            Path png = dir.resolve("ex" + i++ + ".png");
            FigureTemplates.Rendered r = templates.render(e.template(), json.readTree(e.params()), png);

            BufferedImage img = ImageIO.read(png.toFile());
            assertThat(img.getType()).as(e.title()).isEqualTo(BufferedImage.TYPE_BYTE_GRAY);
            assertThat(img.getWidth()).isEqualTo(r.widthPx());
            assertThat(img.getHeight()).isEqualTo(r.heightPx());
            assertThat(r.widthCm()).as(e.title()).isBetween(1.5, 8.2);
            assertThat(r.widthCm()).isCloseTo(r.widthPx() / 600.0 * 2.54, org.assertj.core.data.Offset.offset(0.01));
            assertThat(darkPixels(img)).as(e.title() + ": 무언가 그려짐").isGreaterThan(1000);
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', value = {
            "sector|{\"angle\":0}",
            "sector|{\"angle\":400}",
            "sector|{\"radiusLabel\":\"6 cm\"}",
            "sector|{\"angle\":360,\"angleLabel\":\"x\"}",
            "sector|{\"angle\":90,\"color\":\"red\"}",
            "triangle|{\"angleB\":100,\"angleC\":80}",
            "triangle|{\"angleB\":2,\"angleC\":80}",
            "triangle|{\"sides\":{\"AB\":1,\"BC\":2,\"CA\":3}}",
            "triangle|{\"angleB\":50,\"angleC\":60,\"angleLabels\":{\"D\":\"x\"}}",
            "triangle|{\"angleB\":50,\"angleC\":60,\"sideLabels\":{\"AB\":\"아주아주아주아주긴표시글자입니다\"}}",
            "parallel_lines|{\"angle\":10}",
            "parallel_lines|{\"angle\":60,\"angleLabels\":{\"R1\":\"x\"}}",
            "polygon|{\"n\":2}",
            "polygon|{\"n\":13}",
            "polygon|{\"n\":4,\"interiorAngles\":[90,90,90,100]}",
            "polygon|{\"n\":4,\"interiorAngles\":[170,10,170,10]}",
            "polygon|{\"n\":5,\"interiorLabels\":[\"x\"]}",
            "coordinate_line|{\"lines\":[]}",
            "coordinate_line|{\"lines\":[{\"slope\":30,\"intercept\":0}]}",
            "coordinate_line|{\"lines\":[{\"slope\":0,\"intercept\":40}]}",
            "coordinate_line|{\"lines\":[{\"slope\":1,\"intercept\":0}],\"xMin\":2}",
            "coordinate_line|{\"lines\":[{\"slope\":1,\"intercept\":0}],\"points\":[{\"x\":9,\"y\":0}]}",
            "coordinate_parabola|{\"parabolas\":[{\"a\":0,\"p\":0,\"q\":0}]}",
            "coordinate_parabola|{\"parabolas\":[{\"a\":1,\"p\":8,\"q\":0}]}",
            "number_line|{\"min\":0,\"max\":1}",
            "number_line|{\"min\":-30,\"max\":0}",
            "number_line|{\"min\":-3,\"max\":3,\"points\":[{\"x\":5}]}",
            "number_line|{\"min\":-3,\"max\":3,\"ranges\":[{\"from\":2,\"to\":1}]}",
            "number_line|{\"min\":-3,\"max\":3,\"ranges\":[{}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":100}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":30,\"angleLabel\":\"x°\",\"arcLabel\":\"3 cm\",\"areaLabel\":\"9 cm²\"},{\"angle\":100}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":200},{\"angle\":200}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":5},{\"angle\":100}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":90,\"start\":0},{\"angle\":90,\"start\":45}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":90,\"start\":0},{\"angle\":90}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":90},{\"angle\":90}],\"angleLabel\":\"x\"}",
            "circle_sectors|{\"sectors\":[{\"angle\":90,\"label\":\"x\"},{\"angle\":90}]}",
            "circle_sectors|{\"sectors\":[{\"angle\":60},{\"angle\":60},{\"angle\":60},{\"angle\":60},{\"angle\":60}]}",
            "unknown|{}"})
    void 범위를_벗어난_값이나_모르는_칸은_예외다(String name, String params) throws Exception {
        JsonNode node = json.readTree(params);
        assertThatThrownBy(() -> templates.render(name, node, dir.resolve("x.png")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageMatching(".*[가-힣].*");
    }

    @Test
    void 각도는_실제_값에_가깝게_그린다_부채꼴_중심각이_작으면_그림_폭이_좁다() throws Exception {
        FigureTemplates.Rendered narrow = templates.render("sector", json.readTree("{\"angle\":30}"), dir.resolve("a.png"));
        FigureTemplates.Rendered wide = templates.render("sector", json.readTree("{\"angle\":150}"), dir.resolve("b.png"));

        assertThat(narrow.widthPx()).isLessThan(wide.widthPx() / 2);
    }

    @Test
    void 표시_글자가_있으면_그림이_그만큼_넓어진다() throws Exception {
        FigureTemplates.Rendered plain = templates.render("triangle",
                json.readTree("{\"angleB\":60,\"angleC\":60,\"vertexLabels\":[\"\",\"\",\"\"]}"), dir.resolve("a.png"));
        FigureTemplates.Rendered labeled = templates.render("triangle",
                json.readTree("{\"angleB\":60,\"angleC\":60,\"sideLabels\":{\"BC\":\"10 cm\",\"AB\":\"10 cm\",\"CA\":\"10 cm\"}}"),
                dir.resolve("b.png"));

        assertThat(labeled.widthPx()).isGreaterThan(plain.widthPx());
        assertThat(labeled.heightPx()).isGreaterThan(plain.heightPx());
    }

    @Test
    void 원_안_부채꼴은_시작각을_빼면_마주_보게_놓이고_겹치지_않는_시작각은_그대로_받는다() throws Exception {
        FigureTemplates.Rendered auto = templates.render("circle_sectors", json.readTree(
                "{\"sectors\":[{\"angle\":50,\"angleLabel\":\"50°\",\"arcLabel\":\"x cm\"},"
                        + "{\"angle\":100,\"angleLabel\":\"100°\",\"arcLabel\":\"6 cm\"}]}"), dir.resolve("a.png"));
        // 끝이 맞닿은 부채꼴(0~90, 90~180)은 겹침이 아니다
        FigureTemplates.Rendered touching = templates.render("circle_sectors", json.readTree(
                "{\"sectors\":[{\"angle\":90,\"start\":0},{\"angle\":90,\"start\":90},{\"angle\":180,\"start\":180}]}"),
                dir.resolve("b.png"));

        // 호 길이 치수선이 원 바깥 양쪽에 있어 원(지름 3.2cm)보다 넓다
        assertThat(auto.widthCm()).isGreaterThan(4.0).isLessThan(8.0);
        assertThat(touching.widthCm()).isBetween(3.2, 4.0);
    }

    private static long darkPixels(BufferedImage img) {
        long n = 0;
        var raster = img.getRaster();
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                if (raster.getSample(x, y, 0) < 128) {
                    n++;
                }
            }
        }
        return n;
    }
}
