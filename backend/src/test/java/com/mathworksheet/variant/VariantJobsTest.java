package com.mathworksheet.variant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.domain.SourceKind;
import com.mathworksheet.problem.repository.ProblemRepository;

/** 변형 만들기 작업: 가짜 LLM(진짜 API 호출 없음)으로 검산·저장·재사용·실패를 확인한다 */
@SpringBootTest
@Import(VariantJobsTest.Fakes.class)
class VariantJobsTest {

    /** 테스트마다 바꾸는 가짜 답 */
    static final class Script {
        static volatile String figureMode = "none";
        static volatile String variantAnswer = "7";
        static volatile String solvedAnswer = "7";
        /** 변형 본문에 붙여 테스트마다 다른 요청이 되게 한다(AI 저장본이 테스트끼리 섞이지 않게) */
        static volatile String tag = "";
        static volatile String templateParams = "{}";
        static final AtomicInteger variantCalls = new AtomicInteger();
        static final java.util.List<String> variantPrompts = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        static final AtomicInteger solveCalls = new AtomicInteger();
    }

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        LlmClient fakeLlm() {
            ObjectMapper json = new ObjectMapper();
            return r -> {
                String out = switch (r.purpose()) {
                    case VARIANT -> {
                        Script.variantCalls.incrementAndGet();
                        Script.variantPrompts.add(r.user());
                        com.fasterxml.jackson.databind.node.ObjectNode o = json.createObjectNode();
                        boolean impossible = "impossible".equals(Script.figureMode);
                        boolean template = "template".equals(Script.figureMode);
                        o.put("figureMode", Script.figureMode);
                        var figures = o.putArray("templates");
                        if (template) {
                            figures.addObject().put("name", "sector").put("params", Script.templateParams);
                        }
                        o.put("body", impossible ? "" : (template ? "[그림:새그림1]\n" : "")
                                + "어떤 수에 2를 곱하면 14가 된다. 이 수를 구하시오." + Script.tag);
                        o.putArray("choices");
                        if (impossible) {
                            o.putArray("answers");
                        } else {
                            o.putArray("answers").add(Script.variantAnswer);
                        }
                        o.put("choiceAnswer", 0);
                        o.put("explanation", impossible ? "" : "x×2=14이므로 x=7이다.");
                        o.put("rubric", "");
                        o.put("changes", impossible ? "" : "숫자와 상황을 바꿈");
                        yield o.toString();
                    }
                    case SOLVE -> {
                        Script.solveCalls.incrementAndGet();
                        yield "{\"work\":\"14÷2\",\"answers\":[\"" + Script.solvedAnswer + "\"],\"choiceAnswer\":0}";
                    }
                    default -> throw new IllegalStateException("이 테스트에서 부르지 않는 용도: " + r.purpose());
                };
                try {
                    return new LlmClient.Response(json.readTree(out), r.model(), 100, 100, 1, false);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
        }
    }

    @Autowired
    VariantJobs jobs;

    @Autowired
    ProblemRepository problems;

    @Autowired
    com.mathworksheet.problem.service.ProblemService problemService;

    @BeforeEach
    void reset() {
        Script.figureMode = "none";
        Script.variantAnswer = "7";
        Script.solvedAnswer = "7";
        Script.variantCalls.set(0);
        Script.solveCalls.set(0);
        Script.variantPrompts.clear();
        Script.templateParams = "{\"angle\":120,\"radiusLabel\":\"6 cm\",\"angleLabel\":\"120°\"}";
        Script.tag = "#" + System.nanoTime();
    }

    private Problem origin(String body) {
        // 실행마다 다른 글: AI 저장본 폴더가 실행 사이에 남아 있어도 이전 답을 다시 쓰지 않게
        Problem p = new Problem(ProblemType.SHORT, body + Script.tag, "샘플 교재", "중1", 10, "3");
        p.enterAnswer("5");
        p.setDifficulty("중", "AI");
        return problems.saveAndFlush(p);
    }

    private VariantJobs.JobView await(String id) throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            VariantJobs.JobView v = jobs.view(id);
            if ("DONE".equals(v.state())) {
                return v;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("변형 작업이 끝나지 않음");
    }

    @Test
    void 검산을_통과한_변형은_AI_변형으로_저장되고_다음에는_저장본을_다시_쓴다() throws Exception {
        Problem origin = origin("어떤 수에 3을 곱하면 15가 된다. 이 수를 구하시오.(통과)");

        VariantJobs.JobView first = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 1)), List.of()));

        VariantJobs.ItemResult r = first.results().getFirst();
        assertThat(r.failures()).isEmpty();
        assertThat(r.variantIds()).hasSize(1);
        assertThat(r.reused()).isZero();
        Problem v = problems.findById(r.variantIds().getFirst()).orElseThrow();
        assertThat(v.getSourceKind()).isEqualTo(SourceKind.AI_VARIANT);
        assertThat(v.getOriginProblemId()).isEqualTo(origin.getId());
        assertThat(v.getQualityStatus()).as("검산 통과 변형은 확인 필요 없음").isEqualTo(QualityStatus.NORMAL);
        assertThat(v.getAnswer()).isEqualTo("7");
        assertThat(v.getExplanationSummary()).contains("x=7");
        assertThat(v.getDifficulty()).isEqualTo("중");
        assertThat(v.getAiLog()).contains("VARIANT").contains("독립 풀이 같음");

        int calls = Script.variantCalls.get();
        VariantJobs.JobView again = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 1)), List.of()));
        assertThat(again.results().getFirst().reused()).isEqualTo(1);
        assertThat(again.results().getFirst().variantIds()).containsExactly(v.getId());
        assertThat(Script.variantCalls.get()).as("저장본을 쓰면 AI를 부르지 않는다").isEqualTo(calls);

        // 지금 시험지에 이미 있는 변형은 다시 쓰지 않고 새로 만든다
        VariantJobs.JobView third = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 1)), List.of(v.getId())));
        assertThat(third.results().getFirst().reused()).isZero();
        assertThat(third.results().getFirst().variantIds()).doesNotContain(v.getId()).hasSize(1);
    }

    @Test
    void 독립_풀이와_답이_다르면_다시_만들고_세_번_모두_다르면_만들지_않는다() throws Exception {
        Script.solvedAnswer = "8";
        Problem origin = origin("어떤 수에 4를 곱하면 20이 된다. 이 수를 구하시오.(불일치)");

        VariantJobs.JobView view = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 1)), List.of()));

        assertThat(view.results().getFirst().variantIds()).isEmpty();
        assertThat(view.results().getFirst().failures()).anyMatch(f -> f.startsWith("검산 불일치"));
        assertThat(Script.variantCalls.get()).isEqualTo(VariantService.MAX_ATTEMPTS);
        assertThat(problems.findByOriginProblemId(origin.getId())).isEmpty();
    }

    @Test
    void 그림_속_숫자를_바꿔야_하는데_맞는_틀이_없으면_변형하지_않는다() throws Exception {
        Script.figureMode = "impossible";
        Problem origin = origin("오른쪽 그림에서 x의 값을 구하시오.(그림)");

        VariantJobs.JobView view = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 1)), List.of()));

        assertThat(view.results().getFirst().failures()).anyMatch(f -> f.contains("그림 틀이 없어"));
        assertThat(Script.solveCalls.get()).isZero();
    }

    @Test
    void 정답이_없는_문제는_변형하지_않는다() throws Exception {
        Problem p = problems.saveAndFlush(new Problem(ProblemType.SHORT, "정답 없는 문제(변형)", "샘플 교재", "중1", 1, "1"));
        VariantJobs.JobView view = await(jobs.start(List.of(new VariantJobs.Item(p.getId(), 1)), List.of()));
        assertThat(view.results().getFirst().failures()).anyMatch(f -> f.contains("정답이 없는"));
    }

    @Test
    void 같은_원본의_변형_여러_개는_앞에서_만든_변형을_알려_주며_차례로_만든다() throws Exception {
        Problem origin = origin("어떤 수에 5를 곱하면 25가 된다. 이 수를 구하시오.(두 개)");

        VariantJobs.JobView view = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 2)), List.of()));

        assertThat(view.results().getFirst().variantIds()).hasSize(2);
        assertThat(Script.variantPrompts).hasSize(2);
        assertThat(Script.variantPrompts.get(0)).doesNotContain("이미 만든 변형");
        assertThat(Script.variantPrompts.get(1)).contains("이미 만든 변형").contains("어떤 수에 2를 곱하면 14");
    }

    @Test
    void 그림_틀이_없어_변형할_수_없으면_같은_원본의_남은_개수는_다시_시도하지_않는다() throws Exception {
        Script.figureMode = "impossible";
        Problem origin = origin("오른쪽 그림에서 y의 값을 구하시오.(그림 셋)");

        VariantJobs.JobView view = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 3)), List.of()));

        assertThat(view.results().getFirst().failures()).hasSize(3);
        assertThat(Script.variantCalls.get()).isEqualTo(1);
        assertThat(view.done()).isEqualTo(3);
    }

    @Test
    void 그림_틀을_고르면_코드가_그린_그림을_붙여_저장하고_값이_틀리면_다시_고르게_한다() throws Exception {
        Script.figureMode = "template";
        Problem origin = origin("오른쪽 부채꼴의 넓이를 구하시오.(틀)");

        VariantJobs.JobView view = await(jobs.start(List.of(new VariantJobs.Item(origin.getId(), 1)), List.of()));

        long id = view.results().getFirst().variantIds().getFirst();
        var v = problemService.get(id);
        assertThat(v.figures()).hasSize(1);
        assertThat(v.bodyMarkdown()).contains("[그림:" + v.figures().getFirst().marker() + "]").doesNotContain("새그림");
        assertThat(problems.findById(id).orElseThrow().getAiLog()).contains("template(sector)");

        // 범위 밖 값(중심각 400°): 그려 보고 이유를 알려 다시 → 세 번 모두 틀리면 만들지 않는다
        Script.templateParams = "{\"angle\":400}";
        Problem other = origin("오른쪽 부채꼴의 호의 길이를 구하시오.(틀 값 틀림)");
        VariantJobs.JobView bad = await(jobs.start(List.of(new VariantJobs.Item(other.getId(), 1)), List.of()));
        assertThat(bad.results().getFirst().failures()).anyMatch(f -> f.contains("그림 틀 값이 틀렸다"));
        assertThat(Script.solveCalls.get()).as("값이 틀린 그림은 검산하지 않는다").isEqualTo(1);
    }
}
