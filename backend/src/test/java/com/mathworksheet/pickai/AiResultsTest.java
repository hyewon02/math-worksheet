package com.mathworksheet.pickai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.mathworksheet.ai.task.AiTasks;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;

class AiResultsTest {

    @Test
    void 짧은_풀이는_그대로_해설_자리에_쓴다() {
        assertThat(AiResults.sourceExcerpt("3+2=5")).isEqualTo("3+2=5");
        assertThat(AiResults.sourceExcerpt("  ")).isNull();
        assertThat(AiResults.sourceExcerpt(null)).isNull();
    }

    @Test
    void 긴_풀이는_줄_끝에서_자른다() {
        String line = "가".repeat(140);
        String s = line + "\n" + line + "\n" + line;

        assertThat(AiResults.sourceExcerpt(s)).isEqualTo(line + "\n" + line + " …");
    }

    @Test
    void 줄이_길면_수식_중간이_아니라_수식_앞에서_자른다() {
        String s = "가".repeat(290) + "\\(\\frac{1}{2}+\\frac{1}{3}\\)" + "나".repeat(50);

        assertThat(AiResults.sourceExcerpt(s)).isEqualTo("가".repeat(290) + " …");
    }

    @Test
    void 본문_대조가_같으면_기록만_남기고_확인_필요는_붙이지_않는다() {
        Problem p = new Problem(ProblemType.SHORT, "본문", "교과서", "중1", 1, "1");

        AiResults.applyBodyCheck(p, new AiTasks.BodyCheck(true, List.of(), null), "claude-haiku-5-5");

        assertThat(p.qualityReasonList()).isEmpty();
        assertThat(p.hasAiLog("BODY_CHECK")).isTrue();
    }

    @Test
    void 다른_곳이_여러_개면_첫_곳과_나머지_개수를_보여_준다() {
        Problem p = new Problem(ProblemType.SHORT, "본문", "교과서", "중1", 1, "1");
        List<AiTasks.BodyDiff> diffs = List.of(new AiTasks.BodyDiff("다음 문제", "", "섞임"), new AiTasks.BodyDiff("a", "b", "바뀜"));

        AiResults.applyBodyCheck(p, new AiTasks.BodyCheck(false, diffs, null), "m");

        assertThat(p.qualityReasonList()).containsExactly("본문이 원본과 다를 수 있음(AI 섞임: 원본 '다음 문제' / 저장 '' 외 1곳)");
        assertThat(p.getBodyMarkdown()).isEqualTo("본문");
    }

    @Test
    void 똑같거나_띄어쓰기만_다른_차이는_경고하지_않는다() {
        Problem p = new Problem(ProblemType.SHORT, "본문", "교과서", "중1", 1, "1");
        List<AiTasks.BodyDiff> diffs = List.of(new AiTasks.BodyDiff("(2) 정십오각형", "(2) 정십오각형", "바뀜"),
                new AiTasks.BodyDiff("DC의 연장선", "DC 의 연장선", "바뀜"));

        AiResults.applyBodyCheck(p, new AiTasks.BodyCheck(false, diffs, null), "m");

        assertThat(p.qualityReasonList()).isEmpty();
        assertThat(p.getAiLog()).contains("띄어쓰기만 다른 2곳 무시");
    }

    @Test
    void AI가_다르다고만_하고_다른_곳을_말하지_않으면_표시하지_않는다() {
        Problem p = new Problem(ProblemType.SHORT, "본문", "교과서", "중1", 1, "1");

        AiResults.applyBodyCheck(p, new AiTasks.BodyCheck(false, List.of(), null), "m");

        assertThat(p.qualityReasonList()).isEmpty();
    }
}
