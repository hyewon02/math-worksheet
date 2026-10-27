package com.mathworksheet.pdf.answer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.mathworksheet.pdf.answer.FinalAnswer.Method;
import com.mathworksheet.pdf.answer.FinalAnswer.Result;

class FinalAnswerTest {

    @Test
    void 답만_적혀_있으면_그대로가_답이다() {
        assertThat(FinalAnswer.extract("(1) 45°\n(2) 95°")).isEqualTo(new Result("(1) 45°\n(2) 95°", Method.SHORT));
    }

    @Test
    void 하위_문항마다_계산이_적혀_있으면_끝의_등식을_뽑는다() {
        Result r = FinalAnswer.extract("(1) \\(\\angle x+75^{\\circ}+55^{\\circ}=180^{\\circ}, \\angle x=50^{\\circ}\\)\n"
                + "(2) \\(\\angle x=60^{\\circ}+70^{\\circ}=130^{\\circ}\\)");
        assertThat(r.method()).isEqualTo(Method.SUB_EQUATION);
        assertThat(r.answer()).isEqualTo("(1) \\(\\angle x=50^{\\circ}\\) (2) \\(130^{\\circ}\\)");
    }

    @Test
    void 짧은_이름_등식이_여럿이면_계산이_아니라_답_목록이다() {
        Result r = FinalAnswer.extract("\\(\\angle a=50^{\\circ}, \\angle b=80^{\\circ}\\)");
        assertThat(r.answer()).isEqualTo("\\(\\angle a=50^{\\circ}, \\angle b=80^{\\circ}\\)");
    }

    @Test
    void 괄호가_맞지_않는_조각은_답으로_내지_않는다() {
        Result r = FinalAnswer.extract("\\(\\frac{1}{2} \\times(\\) 호의 길이 \\() \\times 9=81,(\\) 호의 길이 \\()=18(\\mathrm{~cm})\\)");
        assertThat(r).isEqualTo(new Result(null, Method.NONE));
    }

    @Test
    void 객관식_풀이는_마지막_따라서_문장의_번호를_뽑는다() {
        Result r = FinalAnswer.extract("한 외각의 크기는 30°이다.\n따라서 옳지 않은 것은 (4)이다.");
        assertThat(r).isEqualTo(new Result("④", Method.CHOICE));
    }

    @Test
    void 따라서_문장의_답을_뽑는다() {
        Result r = FinalAnswer.extract("한 외각이 40°인 정다각형을 정 n각형이라고 하면 n=9\n따라서 구하는 정다각형은 정구각형이다.");
        assertThat(r).isEqualTo(new Result("정구각형", Method.SENTENCE));
    }

    @Test
    void 풀이_마지막_줄의_등식을_뽑는다() {
        Result r = FinalAnswer.extract("(색칠한 부분의 넓이)\n={(정사각형의 넓이)-(사분원의 넓이)}×2 이므로\n=72-18π(cm²)");
        assertThat(r).isEqualTo(new Result("72-18π(cm²)", Method.EQUATION));
    }

    @Test
    void 계산식의_등식이면_오른쪽_값만_뽑고_문자가_있으면_등식째_뽑는다() {
        assertThat(FinalAnswer.extract("(그릇의 부피)\n=1215-36=1179(cm³)").answer()).isEqualTo("1179(cm³)");
        assertThat(FinalAnswer.extract("6 : 2=72° : ∠x이므로 비례식을 풀면\n∠x=36°").answer()).isEqualTo("∠x=36°");
    }

    @Test
    void 규칙으로_못_뽑으면_비워_두고_원문을_바꾸지_않는다() {
        Result r = FinalAnswer.extract("오른쪽 그림과 같이 반원일 때 부채꼴과 활꼴이 같아지므로 이렇게 그린다.\n[그림]");
        assertThat(r).isEqualTo(new Result(null, Method.NONE));
    }
}
