package com.mathworksheet.problem;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.structure.ProblemStructurer;
import com.mathworksheet.problem.structure.ProblemStructurer.ChoiceStyle;
import com.mathworksheet.problem.structure.ProblemStructurer.Structured;

class ProblemStructurerTest {

    @Test
    void 보기_원문자를_떼어_칸으로_나누고_글자는_그대로_둔다() {
        Structured s = ProblemStructurer.structure("함수 \\(f(x)=x^{2}\\)의 최솟값은?\n① \\(-4\\) ② \\(-3\\) ③ \\(-2\\)\n④ \\(-1\\) ⑤ \\(0\\)");

        assertThat(s.body()).isEqualTo("함수 \\(f(x)=x^{2}\\)의 최솟값은?");
        assertThat(s.choices()).containsExactly("\\(-4\\)", "\\(-3\\)", "\\(-2\\)", "\\(-1\\)", "\\(0\\)");
        assertThat(s.style()).isEqualTo(ChoiceStyle.CIRCLED);
        assertThat(s.type()).isEqualTo(ProblemType.CHOICE);
    }

    @Test
    void 괄호_번호가_한_줄에_여러_개면_보기로_인식한다() {
        Structured s = ProblemStructurer.structure("다음 중 가장 큰 수는?\n(1) 3 (2) 5 (3) 7\n(4) 9 (5) 11");

        assertThat(s.choices()).containsExactly("3", "5", "7", "9", "11");
        assertThat(s.style()).isEqualTo(ChoiceStyle.PARENTHESIZED);
    }

    @Test
    void 괄호_번호가_한_줄에_하나씩이어도_짧은_보기면_인식한다() {
        Structured s = ProblemStructurer.structure("옳은 것을 고르면?\n(1) ㄱ\n(2) ㄴ\n(3) ㄱ, ㄴ\n(4) \\(\\frac{1}{2}\\)");

        assertThat(s.choices()).hasSize(4);
    }

    @Test
    void 문장으로_끝나는_소문항은_보기로_보지_않는다() {
        String text = "다음 자료를 보고 물음에 답하시오.\n(1) 평균을 구하시오.\n(2) 중앙값을 구하시오.\n(3) 최빈값을 구하시오.\n(4) 분산을 구하시오.";

        Structured s = ProblemStructurer.structure(text);

        assertThat(s.style()).isEqualTo(ChoiceStyle.NONE);
        assertThat(s.body()).isEqualTo(text);
        assertThat(s.type()).isEqualTo(ProblemType.SHORT);
    }

    @Test
    void 보기가_3개뿐이거나_6번이_있으면_보기로_나누지_않는다() {
        assertThat(ProblemStructurer.structure("값은?\n① 1 ② 2 ③ 3").style()).isEqualTo(ChoiceStyle.NONE);
        assertThat(ProblemStructurer.structure("값은?\n① 1 ② 2 ③ 3 ④ 4 ⑤ 5 ⑥ 6").style()).isEqualTo(ChoiceStyle.NONE);
        // 보기는 못 나눴어도 ①이 있으면 객관식으로 추천한다
        assertThat(ProblemStructurer.structure("값은?\n① 1 ② 2 ③ 3").type()).isEqualTo(ProblemType.CHOICE);
    }

    @Test
    void 보기_상자는_머리글을_떼고_bogi_구역으로_감싼다() {
        // 첫가끝 자모(ᄀ U+1100)도 받는다
        Structured s = ProblemStructurer.structure(
                "옳은 것만을 <보기>에서 있는 대로 고른 것은?\n<보 기>\nᄀ. 첫째\nᄂ. 둘째\n① ᄀ ② ᄂ ③ ᄀ, ᄂ ④ 없음");

        assertThat(s.bogi()).isTrue();
        assertThat(s.body()).isEqualTo("옳은 것만을 <보기>에서 있는 대로 고른 것은?\n\n::: bogi\nᄀ. 첫째\nᄂ. 둘째\n:::");
        assertThat(s.choices()).hasSize(4);
        assertThat(s.separators()).contains("<보 기>");
    }

    @Test
    void 보기가_없으면_본문을_그대로_돌려준다() {
        String text = "  앞 공백과 \\(x^2\\) 수식,   여러 칸 공백을 그대로 둔다.  ";
        assertThat(ProblemStructurer.structure(text).body()).isEqualTo(text);
    }

    @Test
    void 객관식으로_판정된_문제는_문장으로_끝나는_긴_보기도_나누고_글자는_그대로_둔다() {
        String text = "다음 중에서 회전체에 대한 설명으로 옳지 않은 것은?\n(1) 원기둥, 원뿔, 구는 모두 회전체이다.\n"
                + "(2) 회전체를 회전축을 포함하는 평면으로 자른 단면은 다각형이다.\n(3) 단면의 경계는 원이다.\n"
                + "(4) 원뿔을 밑면에 평행한 평면으로 자르면 원 뿔과 원뿔대가 생긴다.\n(5) 구를 평면으로 자른 단면은 항상 원이다.";

        Structured s = ProblemStructurer.splitKnownChoices(text);

        assertThat(s.body()).isEqualTo("다음 중에서 회전체에 대한 설명으로 옳지 않은 것은?");
        assertThat(s.choices()).containsExactly("원기둥, 원뿔, 구는 모두 회전체이다.", "회전체를 회전축을 포함하는 평면으로 자른 단면은 다각형이다.",
                "단면의 경계는 원이다.", "원뿔을 밑면에 평행한 평면으로 자르면 원 뿔과 원뿔대가 생긴다.", "구를 평면으로 자른 단면은 항상 원이다.");
        // 떼어 낸 것은 번호 기호와 사이 공백뿐
        String joined = (s.body() + String.join("", s.choices())).replaceAll("\\s", "");
        assertThat(joined).isEqualTo(text.replaceAll("\\([1-5]\\)", "").replaceAll("\\s", ""));
    }

    @Test
    void 번호가_차례로_4개_이상_없으면_나누지_못한다() {
        assertThat(ProblemStructurer.splitKnownChoices("옳은 것은?\n(1) 가\n(2) 나\n(3) 다")).isNull();
        assertThat(ProblemStructurer.splitKnownChoices("옳은 것은?\n(1) 가 (2) 나 (4) 라 (5) 마")).isNull();
    }
}
