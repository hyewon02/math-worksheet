package com.mathworksheet.ai.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.ai.LlmException;
import com.mathworksheet.ai.task.AiTasks.ProblemInput;

/** 가짜 LLM(정해 둔 JSON을 돌려줌)으로 형식 검사·원문 인용 확인·변형 규칙 검사를 본다 */
class AiTasksTest {

    static final ObjectMapper JSON = new ObjectMapper();

    static final class FakeLlm implements LlmClient {
        final List<Request> requests = new ArrayList<>();
        final Function<Request, String> reply;

        FakeLlm(Function<Request, String> reply) {
            this.reply = reply;
        }

        @Override
        public Response call(Request r) {
            requests.add(r);
            try {
                JsonNode out = JSON.readTree(reply.apply(r));
                return new Response(out, r.model(), 100, 50, 10, false);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    static final ProblemInput P = new ProblemInput("t:1", "한 내각의 크기가 \\(140^{\\circ}\\)인 정다각형을 구하시오.", null,
            "한 외각의 크기는 \\(40^{\\circ}\\)이므로 \\(360^{\\circ} \\div 40^{\\circ}=9\\)\n따라서 정구각형이다.", false, false, 1, null);

    @Test
    void 인용은_원문의_연속된_일부일_때만_정답으로_쓴다() {
        var ok = new AiTasks(new FakeLlm(r -> "{\"found\":true,\"quote\":\"정구각형\"}")).quoteAnswer(P);
        assertThat(ok.valid()).isTrue();
        assertThat(ok.quote()).isEqualTo("정구각형");

        var made = new AiTasks(new FakeLlm(r -> "{\"found\":true,\"quote\":\"정9각형\"}")).quoteAnswer(P);
        assertThat(made.valid()).isFalse();
        assertThat(made.note()).isEqualTo("원문에 없는 글자(인용 아님)");
    }

    @Test
    void 해설_요약에_원문_정답지_이야기가_섞이면_표시한다() {
        var ok = new AiTasks(new FakeLlm(r -> "{\"summary\":\"한 외각이 40°이므로 정구각형이다.\",\"rubric\":\"\"}")).summarize(P);
        var meta = new AiTasks(new FakeLlm(r -> "{\"summary\":\"정답지에는 답만 제시되어 있다. 정구각형\",\"rubric\":\"\"}")).summarize(P);
        assertThat(ok.metaTalk()).isFalse();
        assertThat(meta.metaTalk()).isTrue();
    }

    @Test
    void 형식에_맞지_않는_답은_쓰지_않는다() {
        var ai = new AiTasks(new FakeLlm(r -> "{\"subUnit\":\"없는 소단원\",\"type\":\"x\",\"newType\":false,\"difficulty\":\"매우 어려움\",\"reason\":\"\"}"));
        var unit = new StandardUnits.Unit(1, 2, "평면도형의 성질", List.of("다각형", "원과 부채꼴"));
        assertThatThrownBy(() -> ai.classify(P, unit, List.of(), AiTasks.HAIKU))
                .isInstanceOf(LlmException.class).hasMessageContaining("형식에 맞지 않습니다");
    }

    @Test
    void 분류_지시에는_책의_난이도_표시와_구역_이름이_들어가지_않는다() {
        var fake = new FakeLlm(r -> "{\"subUnit\":\"다각형\",\"type\":\"정다각형 찾기\",\"newType\":false,\"difficulty\":\"중\",\"simple\":false,\"reason\":\"두 단계\"}");
        var unit = new StandardUnits.Unit(1, 2, "평면도형의 성질", List.of("다각형", "원과 부채꼴"));
        var c = new AiTasks(fake).classify(P, unit, List.of(new AiTasks.Typed("다각형", "정다각형 찾기", "")), AiTasks.HAIKU);
        assertThat(c.difficulty()).isEqualTo("중");
        assertThat(fake.requests.getFirst().user()).doesNotContain("●").doesNotContain("기초").doesNotContain("도전");
    }

    @Test
    void 변형은_보기_수_답_개수_원문과_같음_괄호를_규칙으로_검사한다() {
        ProblemInput choice = new ProblemInput("t:2", "다음 중 옳은 것은?", "④", "", false, true, 1, null);
        var v = new AiTasks.Variant("다음 중 옳은 것은?", List.of("1", "2", "2", "4"), List.of("4"), 6, "", "", "", List.of(), null);
        assertThat(AiTasks.ruleProblems(choice, v)).contains("보기가 5개가 아님", "정답 보기 번호가 1~5가 아님", "원문과 같음");

        ProblemInput sub = new ProblemInput("t:3", "(1) … (2) …", "(1) 5 (2) 24", "", false, false, 2, null);
        var w = new AiTasks.Variant("(1) \\(x+1 (2) …", List.of(), List.of("6"), 0, "", "", "", List.of(), null);
        assertThat(AiTasks.ruleProblems(sub, w)).containsExactlyInAnyOrder("답 개수가 하위 문항 수와 다름", "수식 괄호가 맞지 않음");
    }
}
