package com.mathworksheet.worksheet.manuscript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.util.ArrayList;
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
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Manuscript;

/**
 * 유형 연습지 원고(v2 5단계): 회차 제목("유사문제 1회")이 있는 문항에서 번호가 1부터 다시 시작하고, 유형 이름이 문제 구역
 * 맨 앞에 들어간다. 도수분포표(LaTeX 표)와 □가 든 변형 문제. 손으로 쓴 기준 원고(sample-04.md)와 한 글자도 다르지 않아야 한다.
 */
class Sample04ManuscriptTest {

    static final String TOTAL = "도수의 총합이 주어질 때, 도수 구하기";

    static String table(String head, String... rows) {
        StringBuilder t = new StringBuilder("\\begin{tabular}{|c|c|}\n\\hline " + head + " & 학생 수(명) \\\\\n");
        for (String row : rows) {
            t.append("\\hline ").append(row).append(" \\\\\n");
        }
        return t.append("\\hline\n\\end{tabular}").toString();
    }

    static List<Item> items() {
        GroupSnapshot group = new GroupSnapshot(90L, 0,
                "다음은 어느 반 학생들의 줄넘기 기록을 조사하여 나타낸 도수분포표이다. 물음에 답하시오.\n\n"
                        + table("기록(회)", "\\(10^{\\text {이상 }} \\sim 20^{\\text {미만 }}\\) & 4",
                        "\\(20 \\sim 30\\) & 9", "\\(30 \\sim 40\\) & 5", "\\(40 \\sim 50\\) & 2", "합계 & 20"),
                List.of());
        return List.of(
                new Item(short_(1L, "다음은 어느 반 학생 \\(30\\)명의 통학 시간을 조사하여 나타낸 도수분포표이다. \\(A\\)의 값을 구하시오.\n\n"
                        + table("통학 시간(분)", "\\(0^{\\text {이상 }} \\sim 10^{\\text {미만 }}\\) & 4", "\\(10 \\sim 20\\) & 8",
                        "\\(20 \\sim 30\\) & \\(A\\)", "\\(30 \\sim 40\\) & 6", "\\(40 \\sim 50\\) & 3", "합계 & 30"),
                        "\\(9\\)", null, "중", "\\(A=30-(4+8+6+3)=9\\)", true), SpaceSize.NORMAL, "유사문제 1회", TOTAL),
                new Item(choice(2L, "도수분포표에서 계급의 크기가 \\(5\\)이고 어떤 계급이 \\(15\\) 이상 □ 미만일 때, □ 안에 알맞은 수는?",
                        "하", "18", "19", "20", "21", "25"), SpaceSize.NORMAL),
                new Item(short_(3L, "다음은 어느 반 학생들의 몸무게를 조사하여 나타낸 도수분포표이다. 몸무게가 \\(50 \\mathrm{~kg}\\) 이상인 학생은 전체의 몇 \\(\\%\\)인지 구하시오.\n\n"
                        + table("몸무게 \\((\\mathrm{kg})\\)", "\\(35^{\\text {이상 }} \\sim 40^{\\text {미만 }}\\) & 2",
                        "\\(40 \\sim 45\\) & 5", "\\(45 \\sim 50\\) & 8", "\\(50 \\sim 55\\) & 3", "\\(55 \\sim 60\\) & 2", "합계 & 20"),
                        "\\(25 \\%\\)", null, "상",
                        "\\(50 \\mathrm{~kg}\\) 이상인 학생은 \\(3+2=5\\)(명)이므로 \\(\\frac{5}{20} \\times 100=25(\\%)\\)", true),
                        SpaceSize.NORMAL, null, "백분율 구하기"),
                new Item(short_(4L, "어떤 도수분포표에서 도수의 총합이 \\(40\\)이고 어떤 계급의 상대도수가 \\(0.15\\)일 때, 이 계급의 도수를 구하시오.",
                        "\\(6\\)", null, "중", null, false), SpaceSize.NORMAL),
                new Item(short_(5L, "다음은 어느 반 학생 \\(25\\)명의 하루 독서 시간을 조사하여 나타낸 도수분포표이다. \\(A\\)의 값을 구하시오.\n\n"
                        + table("독서 시간(분)", "\\(0^{\\text {이상 }} \\sim 20^{\\text {미만 }}\\) & 3", "\\(20 \\sim 40\\) & 6",
                        "\\(40 \\sim 60\\) & \\(A\\)", "\\(60 \\sim 80\\) & 5", "\\(80 \\sim 100\\) & 4", "합계 & 25"),
                        "\\(7\\)", null, "중", "\\(A=25-(3+6+5+4)=7\\)", true), SpaceSize.NORMAL, "유사문제 2회", TOTAL),
                new Item(short_(6L, "계급의 크기를 구하시오.", "10회", group, "중", null, true), SpaceSize.NORMAL, null, "도수분포표 읽기"),
                new Item(short_(7L, "도수가 가장 큰 계급을 구하시오.", "\\(20\\)회 이상 \\(30\\)회 미만", group, "하", null, true),
                        SpaceSize.NORMAL),
                new Item(choice(8L, "도수분포표에서 계급의 크기가 □이고 가장 작은 계급이 \\(10\\) 이상 \\(14\\) 미만일 때, □ 안에 알맞은 수는?",
                        "상", "2", "3", "4", "5", "6"), SpaceSize.NORMAL));
    }

    @Test
    void 회차_제목과_유형_이름이_든_유형_연습지를_조립하면_기준_원고와_같다() throws Exception {
        Manuscript manuscript = new ManuscriptAssembler().assemble(items(), Sample03ManuscriptTest.NAESIN);

        String expected = Files.readString(PandocTestSupport.worksheetDir().resolve("samples/sample-04.md"))
                .replace("\r\n", "\n");
        assertThat(manuscript.markdown()).isEqualTo(expected);
        assertThat(manuscript.difficulty()).isEqualTo(new DifficultyBand.Counts(2, 4, 2));
    }

    @Test
    void 회차_제목이_나오면_번호가_1부터_다시_시작한다() {
        Manuscript manuscript = new ManuscriptAssembler().assemble(items(), Sample03ManuscriptTest.NAESIN);

        assertThat(manuscript.markdown()).containsSubsequence(
                "::: section\n유사문제 1회\n:::", "num=\"1\"", "num=\"2\"", "num=\"3\"", "num=\"4\"",
                "::: section\n유사문제 2회\n:::", "num=\"1\"", "range=\"2~3\"", "num=\"2\"", "num=\"3\"", "num=\"4\"");
    }

    @Test
    void 회차_제목과_유형_이름의_문장_부호는_글자_그대로_읽히게_이스케이프한다() {
        Manuscript manuscript = new ManuscriptAssembler().assemble(List.of(
                new Item(short_(1L, "본문", "1", null, null, null, false), SpaceSize.NORMAL, "# 1회 *연습*",
                        "[유형] a_b (3.5cm)")),
                Sample03ManuscriptTest.NAESIN);

        // 괄호에 역슬래시를 붙이면 수식 표시 \( \)가 되므로 괄호는 그대로, 대괄호는 문자 참조로
        assertThat(manuscript.markdown()).startsWith("::: section\n\\# 1회 \\*연습\\*\n:::\n\n")
                .contains("::: typelabel\n&#91;유형&#93; a\\_b (3\\.5cm)\n:::\n\n본문");
    }

    @Test
    void 맨_앞_번호_표시는_번호_목록이_되지_않게_닫는_괄호만_이스케이프한다() {
        assertThat(ManuscriptEscaper.escapeLabel("(1) 도수 구하기")).isEqualTo("(1\\) 도수 구하기");
        assertThat(ManuscriptEscaper.escapeLabel("2) 넓이")).isEqualTo("2\\) 넓이");
        assertThat(ManuscriptEscaper.escapeLabel("유형 (가)")).isEqualTo("유형 (가)");
    }

    @Test
    void 회차_제목과_유형_이름이_없으면_예전_원고와_같다() {
        List<Item> plain = items().stream().map(i -> new Item(i.snapshot(), i.space())).toList();

        String markdown = new ManuscriptAssembler().assemble(plain, Sample03ManuscriptTest.NAESIN).markdown();

        assertThat(markdown).doesNotContain("::: section").doesNotContain("typelabel")
                .containsSubsequence("num=\"4\"", "num=\"5\"", "range=\"6~7\"", "num=\"8\"");
    }

    @Test
    void 묶음_문제_중간에는_회차_제목을_넣을_수_없다() {
        List<Item> items = new ArrayList<>(items());
        Item second = items.get(6);
        items.set(6, new Item(second.snapshot(), second.space(), "유사문제 3회", null));

        assertThatThrownBy(() -> new ManuscriptAssembler().assemble(items, Sample03ManuscriptTest.NAESIN))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ProblemSnapshot short_(long id, String body, String answer, GroupSnapshot group, String difficulty,
                                          String explanation, boolean variant) {
        return new ProblemSnapshot(id, 0, ProblemType.SHORT, body, List.of(), answer, AnswerStatus.ENTERED, "", List.of(),
                group, difficulty, explanation, null, variant);
    }

    private static ProblemSnapshot choice(long id, String body, String difficulty, String... numbers) {
        List<ChoiceSnapshot> choices = new ArrayList<>();
        for (int i = 0; i < numbers.length; i++) {
            choices.add(new ChoiceSnapshot(i + 1, "\\(" + numbers[i] + "\\)", false));
        }
        return new ProblemSnapshot(id, 0, ProblemType.CHOICE, body, choices, "③", AnswerStatus.ENTERED, "", List.of(),
                null, difficulty, null, null, true);
    }
}
