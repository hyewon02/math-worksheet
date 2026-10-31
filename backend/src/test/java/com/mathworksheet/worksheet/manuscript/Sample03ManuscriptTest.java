package com.mathworksheet.worksheet.manuscript;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.problem.domain.AnswerStatus;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.worksheet.PandocTestSupport;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.ChoiceSnapshot;
import com.mathworksheet.worksheet.domain.ProblemSnapshot.GroupSnapshot;
import com.mathworksheet.worksheet.domain.SpaceSize;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Item;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Layout;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Manuscript;

/**
 * v2 답지 원고(설계서 8장): 난이도·하위 문항 정답·해설 요약·서술형 채점 기준·변형 문제가 든 스냅샷을 조립하면
 * 손으로 쓴 기준 원고(sample-03.md)와 한 글자도 다르지 않아야 한다. 깨지면 기대값(원고)을 고치지 말고 조립 코드를 고친다.
 */
class Sample03ManuscriptTest {

    static final Layout NAESIN = new Layout(type -> switch (type) {
        case CHOICE -> new BigDecimal("1.0");
        case SHORT -> new BigDecimal("3.0");
        case ESSAY -> new BigDecimal("8.0");
    }, new BigDecimal("8.2"));

    static List<Item> items() {
        GroupSnapshot group = new GroupSnapshot(70L, 0, "\\(a=2\\), \\(b=-3\\)일 때, 다음 물음에 답하시오.", List.of());
        return List.of(
                item(new ProblemSnapshot(1L, 0, ProblemType.CHOICE, "다음 중 소수인 것은?",
                        choices("\\(1\\)", "\\(9\\)", "\\(13\\)", "\\(15\\)", "\\(21\\)"), "③", AnswerStatus.ENTERED,
                        "샘플 교재 10쪽 1번", List.of(), null, "하",
                        "\\(1\\)은 소수도 합성수도 아니다.\n"
                                + "\\(9=3^{2}\\), \\(15=3\\times5\\), \\(21=3\\times7\\)은 합성수이고, \\(13\\)은 약수가 \\(1\\)과 \\(13\\)뿐이므로 소수이다.",
                        null, false)),
                item(new ProblemSnapshot(2L, 0, ProblemType.SHORT,
                        // 빈 줄 뒤 "(1)"로 시작하는 단락: 원고에서 "(1\)"로 이스케이프해 번호 목록이 되지 않게 한다
                        "상자에 사탕이 들어 있다. 다음 물음에 답하시오.\n\n"
                                + "(1) 한 봉지에 \\(9\\)개씩 \\(3\\)봉지를 담았을 때, 담은 사탕은 모두 몇 개인지 구하시오.\n"
                                + "(2) (1)에서 담은 사탕에 \\(8\\)개를 더 넣으면 모두 몇 개인지 구하시오.",
                        List.of(), "(1) 27개\n(2) 35개", AnswerStatus.ENTERED, "샘플 교재 10쪽 2번", List.of(), null, "중",
                        "(1) \\(9\\times3=27\\)(개)\n(2) \\(27+8=35\\)(개)", null, false)),
                item(new ProblemSnapshot(3L, 0, ProblemType.CHOICE, "\\(60\\)을 소인수분해한 것은?",
                        choices("\\(2\\times3\\times10\\)", "\\(2^{2}\\times15\\)", "\\(2^{2}\\times3\\times5\\)",
                                "\\(2\\times3^{2}\\times5\\)", "\\(2^{3}\\times3\\times5\\)"),
                        "③", AnswerStatus.ENTERED, "", List.of(), null, "중",
                        "\\(60=2\\times30=2\\times2\\times15=2^{2}\\times3\\times5\\)이다.", null, true)),
                item(new ProblemSnapshot(4L, 0, ProblemType.ESSAY,
                        "두 수 \\(84\\)와 \\(126\\)의 최대공약수를 소인수분해를 이용하여 구하는 과정을 쓰고, 답을 구하시오.",
                        List.of(), "\\(42\\)", AnswerStatus.ENTERED, "샘플 교재 11쪽 4번", List.of(), null, "상",
                        "\\(84=2^{2}\\times3\\times7\\), \\(126=2\\times3^{2}\\times7\\)이다.\n"
                                + "공통인 소인수의 지수가 작은 것을 곱하면 \\(2\\times3\\times7=42\\)이다.",
                        "\\(84\\)를 소인수분해하기 - 30%\n\\(126\\)을 소인수분해하기 - 30%\n최대공약수 \\(42\\) 구하기 - 40%",
                        false)),
                // 난이도·해설이 없는 문제: 난이도 표에는 "중"으로 나온다
                item(new ProblemSnapshot(5L, 0, ProblemType.SHORT, "일차방정식 \\(2x-1=5\\)의 해를 구하시오.", List.of(),
                        "\\(x=3\\)", AnswerStatus.ENTERED, "샘플 교재 12쪽 5번", List.of(), null)),
                item(new ProblemSnapshot(6L, 0, ProblemType.ESSAY,
                        "어떤 수에 \\(3\\)을 곱한 후 \\(4\\)를 빼었더니 \\(17\\)이 되었다. 어떤 수를 \\(x\\)로 놓고 방정식을 세워 어떤 수를 구하시오.",
                        List.of(), "\\(7\\)", AnswerStatus.ENTERED, "", List.of(), null, "상",
                        "\\(3x-4=17\\)에서 \\(3x=21\\)이므로 \\(x=7\\)이다.",
                        "방정식 \\(3x-4=17\\)을 세우기 - 3점\n방정식을 풀어 \\(x=7\\) 구하기 - 2점", true)),
                item(new ProblemSnapshot(7L, 0, ProblemType.SHORT, "\\(a+b\\)의 값을 구하시오.", List.of(), "\\(-1\\)",
                        AnswerStatus.ENTERED, "샘플 교재 13쪽 7번", List.of(), group, "하", null, null, false)),
                item(new ProblemSnapshot(8L, 0, ProblemType.SHORT, "\\(ab\\)의 값을 구하시오.", List.of(), "\\(-6\\)",
                        AnswerStatus.ENTERED, "샘플 교재 13쪽 8번", List.of(), group, "중",
                        "\\(ab=2\\times(-3)=-6\\)이다.", null, false)));
    }

    @Test
    void 난이도_해설_채점_기준_변형이_든_문제지를_조립하면_기준_원고와_같다() throws Exception {
        Manuscript manuscript = new ManuscriptAssembler().assemble(items(), NAESIN);

        String expected = Files.readString(PandocTestSupport.worksheetDir().resolve("samples/sample-03.md"))
                .replace("\r\n", "\n");
        assertThat(manuscript.markdown()).isEqualTo(expected);
        assertThat(manuscript.difficulty()).isEqualTo(new DifficultyBand.Counts(2, 4, 2));
        assertThat(manuscript.bandWidthCm()).isEqualByComparingTo("7.6");
        assertThat(manuscript.figureFiles()).as("띠 그래프는 이미지 저장소 그림이 아니다").isEmpty();
    }

    @Test
    void 난이도가_있는_문제가_하나도_없으면_난이도_정리_구역을_넣지_않는다() {
        Manuscript manuscript = new ManuscriptAssembler().assemble(List.of(
                item(new ProblemSnapshot(5L, 0, ProblemType.SHORT, "본문", List.of(), "4", AnswerStatus.ENTERED, "",
                        List.of(), null))), NAESIN);

        assertThat(manuscript.markdown()).doesNotContain("difficulty").startsWith("::: {.problem num=\"1\"");
        assertThat(manuscript.difficulty()).isNull();
    }

    @Test
    void 알_수_없는_난이도_값은_없는_것으로_보고_중으로_센다() {
        Manuscript manuscript = new ManuscriptAssembler().assemble(List.of(
                item(new ProblemSnapshot(1L, 0, ProblemType.SHORT, "가", List.of(), "1", AnswerStatus.ENTERED, "",
                        List.of(), null, "상", null, null, false)),
                item(new ProblemSnapshot(2L, 0, ProblemType.SHORT, "나", List.of(), "2", AnswerStatus.ENTERED, "",
                        List.of(), null, "어려움", null, null, false))), NAESIN);

        assertThat(manuscript.markdown()).contains("1 상\n2 중\n:::");
        assertThat(manuscript.difficulty()).isEqualTo(new DifficultyBand.Counts(0, 1, 1));
    }

    private static Item item(ProblemSnapshot p) {
        return new Item(p, SpaceSize.NORMAL);
    }

    private static List<ChoiceSnapshot> choices(String... contents) {
        List<ChoiceSnapshot> out = new java.util.ArrayList<>();
        for (int i = 0; i < contents.length; i++) {
            out.add(new ChoiceSnapshot(i + 1, contents[i], false));
        }
        return out;
    }
}
