package com.mathworksheet.problem.quality;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProblemChecksTest {

    @Test
    void 질문이_두_번_끝나면_합쳐진_문제로_본다() {
        String body = "오른쪽 그림은 정 \\(n\\) 각형\n모양의 그릇의 일부이다. \\(n\\) 의 값을 구하시오.\n[그림:a]\n"
                + "한 내각의 크기가 \\(162^{\\circ}\\) 인 정다각형의 내각의 크기의 합을 구하고, 그 풀이 과정을 쓰시오.";
        assertThat(ProblemChecks.reasons(body, "15", 0)).containsExactly(ProblemChecks.MERGED);
    }

    @Test
    void 하위_문항과_단서_줄은_합쳐진_것으로_보지_않는다() {
        String body = "다음을 구하시오.\n(1) 팔각형의 대각선의 개수를 구하시오.\n(2) 십이각형의 대각선의 개수를 구하시오.\n(단, 풀이 과정을 자세히 쓰시오.)";
        assertThat(ProblemChecks.merged(body)).isFalse();
    }

    @Test
    void 출처_문구나_아주_긴_본문은_옆_칼럼으로_본다() {
        assertThat(ProblemChecks.mixedColumn("넓이를 구하시오.\n읽을거리\n로봇 설계사 이야기 [출처: 예시 자료, 2020]")).isTrue();
        assertThat(ProblemChecks.mixedColumn("가".repeat(261))).isTrue();
        assertThat(ProblemChecks.mixedColumn("가".repeat(260))).isFalse();
    }

    @Test
    void 수식_글자는_본문_길이에_세지_않는다() {
        assertThat(ProblemChecks.mixedColumn("\\(" + "x".repeat(500) + "\\)의 값을 구하시오.")).isFalse();
    }

    @Test
    void 정답이_없으면_표시한다() {
        assertThat(ProblemChecks.reasons("값을 구하시오.", null, 0)).containsExactly(ProblemChecks.NO_ANSWER);
        assertThat(ProblemChecks.reasons("값을 구하시오.", "  ", 0)).containsExactly(ProblemChecks.NO_ANSWER);
    }

    @Test
    void 소문항이_여럿인데_답이_하나면_표시한다() {
        assertThat(ProblemChecks.reasons("다음을 구하시오.\n(1) 가\n(2) 나\n(3) 다", "120^{\\circ}", 3))
                .containsExactly("소문항은 3개인데 답이 하나뿐임(정답 확인)");
    }

    @Test
    void 소문항_답이_여러_모양이어도_개수를_센다() {
        assertThat(ProblemChecks.answerNumbers("(1) 110°\n(2) 75°")).isEqualTo(2);
        assertThat(ProblemChecks.answerNumbers("（1） 27 （2） 170")).isEqualTo(2);
        assertThat(ProblemChecks.answerNumbers("⑴ 27개 ⑵ 35개")).isEqualTo(2);
        assertThat(ProblemChecks.reasons("다음을 구하시오.", "(1) 외각 (2) 내각", 2)).isEmpty();
    }

    @Test
    void 정상_문제에는_아무것도_붙이지_않는다() {
        assertThat(ProblemChecks.reasons("\\(2+3\\)의 값을 구하시오.", "5", 0)).isEmpty();
    }

    @Test
    void 본문은_null이어도_실패하지_않는다() {
        assertThat(ProblemChecks.merged(null)).isFalse();
    }

    @Test
    void 그림을_줄여_글자가_8pt보다_작아지면_표시한다() {
        // 단 8.2cm의 80% = 6.56cm. 13.12cm 그림은 절반으로 줄어 10pt 글자가 5pt가 된다
        assertThat(ProblemChecks.figureTextTooSmall(13.12, 10.0, 8.2)).contains("약 5pt");
    }

    @Test
    void 줄이지_않거나_줄여도_충분하거나_글자_정보가_없으면_표시하지_않는다() {
        assertThat(ProblemChecks.figureTextTooSmall(3.82, 6.0, 8.2)).isNull();
        assertThat(ProblemChecks.figureTextTooSmall(7.0, 10.0, 8.2)).isNull();
        assertThat(ProblemChecks.figureTextTooSmall(13.12, null, 8.2)).isNull();
    }
}
