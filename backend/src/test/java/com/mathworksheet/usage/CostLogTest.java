package com.mathworksheet.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.ai.RecordingLlmClient;

/** 사용 요금 기록과 화면용 집계. 진짜 AI·Mathpix 호출 없음. 다른 테스트와 섞이지 않게 자기 DB를 쓴다 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:costlog;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class CostLogTest {

    @Autowired
    CostLog costs;

    @Autowired
    ApiCostRepository repository;

    @Autowired
    MockMvc mvc;

    @BeforeEach
    void clear() {
        repository.deleteAll();
    }

    @Test
    void AI와_Mathpix_비용을_오늘_이번_달_전체로_나눠_보여_준다() throws Exception {
        costs.ai("해설 요약", "claude-haiku-5-5", 1000, 200, 0.0002);
        costs.ai("해설 요약", "claude-haiku-5-5", 1000, 200, 0.0002);
        costs.ai("본문 대조(확인 필요 표시만)", "claude-sonnet-5-5", 2000, 100, 0.005);
        costs.mathpix(36);

        CostLog.Summary s = costs.summary();

        assertThat(s.today().aiDollars()).isEqualTo(0.0054, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(s.today().mathpixDollars()).isEqualTo(0.18, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(s.month().calls()).isEqualTo(4);
        assertThat(s.total().lines()).anySatisfy(l -> {
            assertThat(l.purpose()).isEqualTo("해설 요약");
            assertThat(l.calls()).isEqualTo(2);
        });
        assertThat(s.recent()).hasSize(4);
        assertThat(s.recent().getFirst().service()).isEqualTo(ApiCost.MATHPIX);
        assertThat(s.recent().getFirst().pages()).isEqualTo(36);

        mvc.perform(get("/api/usage/costs")).andExpect(status().isOk()).andExpect(jsonPath("$.today.calls").value(4));
    }

    @Test
    void 저장본으로_대신한_AI_호출은_0원이라_기록하지_않는다() {
        ObjectMapper json = new ObjectMapper();
        LlmClient fake = r -> new LlmClient.Response(json.createObjectNode(), "claude-haiku-5-5", 100, 10, 1, r.user().equals("저장본"));
        RecordingLlmClient recording = new RecordingLlmClient(fake, costs);

        recording.call(new LlmClient.Request(LlmClient.Purpose.SUMMARY, "claude-haiku-5-5", "s", "새 요청", "x", json.createObjectNode(), 10, "low"));
        recording.call(new LlmClient.Request(LlmClient.Purpose.SUMMARY, "claude-haiku-5-5", "s", "저장본", "x", json.createObjectNode(), 10, "low"));

        assertThat(repository.findAll()).singleElement().satisfies(c -> {
            assertThat(c.getPurpose()).isEqualTo("해설 요약·채점 기준");
            assertThat(c.getInputTokens()).isEqualTo(100);
        });
        assertThat(recording.needsKey()).isFalse();
    }
}
