package com.mathworksheet.figuretemplate;

import java.util.List;

/** 틀마다 2~3개 예시(테스트와 인쇄 확인용 docx). params는 JSON 글자 */
public final class FigureTemplateExamples {

    public record Example(String template, String title, String params) {
    }

    private FigureTemplateExamples() {
    }

    public static List<Example> all() {
        return List.of(
                new Example("sector", "부채꼴 중심각 120°, 반지름 6 cm, 호 표시",
                        "{\"angle\":120,\"radiusLabel\":\"6 cm\",\"angleLabel\":\"120°\",\"arcLabel\":\"4π cm\",\"centerLabel\":\"O\"}"),
                new Example("sector", "부채꼴 중심각 x°(실제 45°), 점 A·B",
                        "{\"angle\":45,\"radiusLabel\":\"8 cm\",\"angleLabel\":\"x°\",\"centerLabel\":\"O\",\"pointLabels\":[\"A\",\"B\"]}"),
                new Example("sector", "원, 반지름 r",
                        "{\"angle\":360,\"radiusLabel\":\"5 cm\",\"centerLabel\":\"O\"}"),
                new Example("circle_sectors", "원 O, 중심각 50°·100°, 호 x cm·6 cm(교과서 b3f6_p22_1과 같은 모양)",
                        "{\"sectors\":[{\"angle\":50,\"angleLabel\":\"50°\",\"arcLabel\":\"x cm\"},{\"angle\":100,\"angleLabel\":\"100°\",\"arcLabel\":\"6 cm\"}]}"),
                new Example("circle_sectors", "좁은 부채꼴의 중심각과 넓이: 넓이는 원 바깥에",
                        "{\"sectors\":[{\"angle\":30,\"angleLabel\":\"x°\",\"areaLabel\":\"9 cm²\"},{\"angle\":160,\"angleLabel\":\"160°\",\"areaLabel\":\"48 cm²\"}]}"),
                new Example("circle_sectors", "부채꼴 셋(합 360), 넓이 표시",
                        "{\"sectors\":[{\"angle\":120,\"angleLabel\":\"120°\",\"areaLabel\":\"24 cm²\"},{\"angle\":90,\"angleLabel\":\"x°\",\"areaLabel\":\"S\"},{\"angle\":150,\"angleLabel\":\"150°\",\"arcLabel\":\"10 cm\"}]}"),
                new Example("circle_sectors", "시작각 지정, 점 이름·반지름 표시",
                        "{\"sectors\":[{\"angle\":40,\"start\":20,\"angleLabel\":\"40°\",\"arcLabel\":\"4 cm\",\"pointLabels\":[\"A\",\"B\"]},{\"angle\":80,\"start\":150,\"angleLabel\":\"80°\",\"arcLabel\":\"x cm\",\"pointLabels\":[\"C\",\"D\"]}],\"radiusLabel\":\"6 cm\"}"),
                new Example("triangle", "삼각형 두 각 50°·65°, 나머지 각 x",
                        "{\"angleB\":50,\"angleC\":65,\"angleLabels\":{\"A\":\"x\",\"B\":\"50°\",\"C\":\"65°\"}}"),
                new Example("triangle", "직각삼각형 세 변 3·4·5, 변 표시 일부",
                        "{\"sides\":{\"AB\":3,\"BC\":4,\"CA\":5},\"sideLabels\":{\"AB\":\"3 cm\",\"BC\":\"4 cm\"},\"angleLabels\":{\"C\":\"x\"}}"),
                new Example("triangle", "둔각삼각형, 외부 이름 없음",
                        "{\"angleB\":25,\"angleC\":35,\"vertexLabels\":[\"\",\"\",\"\"],\"angleLabels\":{\"A\":\"120°\"},\"sideLabels\":{\"BC\":\"a\"}}"),
                new Example("parallel_lines", "평행선 동위각 55°와 x",
                        "{\"angle\":55,\"angleLabels\":{\"P1\":\"55°\",\"Q1\":\"x\"},\"lineLabels\":[\"l\",\"m\"]}"),
                new Example("parallel_lines", "평행선 엇각 125°(둔각)와 y, 교점 이름",
                        "{\"angle\":125,\"angleLabels\":{\"P3\":\"y\",\"Q1\":\"125°\"},\"lineLabels\":[\"l\",\"m\"],\"pointLabels\":[\"P\",\"Q\"]}"),
                new Example("polygon", "정오각형 한 내각 x",
                        "{\"n\":5,\"interiorLabels\":[\"x\",\"\",\"\",\"\",\"\"],\"vertexLabels\":[\"A\",\"B\",\"C\",\"D\",\"E\"]}"),
                new Example("polygon", "사각형 내각 95°·80°·110°·x",
                        "{\"n\":4,\"interiorAngles\":[95,80,110,75],\"interiorLabels\":[\"95°\",\"80°\",\"110°\",\"x\"]}"),
                new Example("polygon", "정육각형 한 외각",
                        "{\"n\":6,\"exteriorLabels\":[\"\",\"x\",\"\",\"\",\"\",\"\"]}"),
                new Example("coordinate_line", "직선 y=2x-1과 y절편",
                        "{\"lines\":[{\"slope\":2,\"intercept\":-1,\"label\":\"y=2x-1\"}],\"points\":[{\"x\":0,\"y\":-1,\"label\":\"A\"}]}"),
                new Example("coordinate_line", "두 직선과 교점, 모눈",
                        "{\"lines\":[{\"slope\":-1,\"intercept\":3,\"label\":\"l\"},{\"slope\":0.5,\"intercept\":0,\"label\":\"m\"}],"
                                + "\"points\":[{\"x\":2,\"y\":1,\"label\":\"P\",\"guides\":true}],\"grid\":true,\"xMin\":-4,\"xMax\":5,\"yMin\":-3,\"yMax\":5}"),
                new Example("coordinate_line", "세로선 x=3과 가로선 y=-2",
                        "{\"lines\":[{\"x\":3,\"label\":\"x=3\"},{\"slope\":0,\"intercept\":-2,\"label\":\"y=-2\"}],\"xTicks\":[3],\"yTicks\":[-2]}"),
                new Example("coordinate_parabola", "y=x²-2, 꼭짓점 A",
                        "{\"parabolas\":[{\"a\":1,\"p\":0,\"q\":-2,\"label\":\"y=x²-2\",\"vertexLabel\":\"A\"}]}"),
                new Example("coordinate_parabola", "y=-1/2(x-2)²+3, 축",
                        "{\"parabolas\":[{\"a\":-0.5,\"p\":2,\"q\":3,\"vertexLabel\":\"P\",\"axis\":true}],\"xMin\":-2,\"xMax\":6,\"yMin\":-3,\"yMax\":5}"),
                new Example("number_line", "수직선 위 점 A(-2), B(1.5)",
                        "{\"min\":-4,\"max\":4,\"points\":[{\"x\":-2,\"label\":\"A\"},{\"x\":1.5,\"label\":\"B\"}]}"),
                new Example("number_line", "부등식의 해 x>-1",
                        "{\"min\":-3,\"max\":5,\"ranges\":[{\"from\":-1,\"fromClosed\":false}]}"),
                new Example("number_line", "범위 -2≤x<3",
                        "{\"min\":-5,\"max\":5,\"ranges\":[{\"from\":-2,\"to\":3,\"toClosed\":false}]}"));
    }
}
