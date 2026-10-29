package com.mathworksheet.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.ProblemType;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.worksheet.PandocTestSupport;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProblemEditApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    ProblemRepository problems;

    final ObjectMapper json = new ObjectMapper();

    Problem saved(ProblemType type, String body, String... choices) {
        Problem p = new Problem(type, body, "샘플 교재", "중1", 10, "3");
        for (String c : choices) {
            p.addChoice(c);
        }
        return problems.saveAndFlush(p);
    }

    String edit(Problem p, String body, List<String> choices, String answer, String summary) throws Exception {
        java.util.Map<String, Object> req = new java.util.HashMap<>();
        req.put("version", p.getVersion());
        req.put("type", p.getType().name());
        req.put("bodyMarkdown", body);
        req.put("choices", choices);
        req.put("answer", answer);
        req.put("answerLater", answer == null);
        req.put("explanationSummary", summary);
        req.put("rubric", null);
        return json.writeValueAsString(req);
    }

    @Test
    void 고친_본문과_보기는_보낸_글자_그대로_저장된다() throws Exception {
        PandocTestSupport.pandocOrSkip(Path.of("build"));
        Problem p = saved(ProblemType.CHOICE, "다음 중  옳은 것은?", "1", "2", "3", "4", "5");
        // 공백 두 칸·줄 끝 공백도 선생님이 쓴 그대로(코드가 정리하지 않는다)
        String body = "다음 중  옳지 않은 것은? \n\\(x^{2}\\) 를 보시오.";
        mvc.perform(put("/api/problems/" + p.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit(p, body, List.of("ㄱ", "ㄴ", "ㄱ, ㄴ", "\\(\\frac{1}{2}\\)"), "②", "요약입니다.")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failedMath").isEmpty())
                .andExpect(jsonPath("$.problem.answer").value("②"))
                .andExpect(jsonPath("$.problem.explanationSummary").value("요약입니다."))
                .andExpect(jsonPath("$.problem.choices.length()").value(4));
        Problem after = problems.findById(p.getId()).orElseThrow();
        assertThat(after.getBodyMarkdown()).isEqualTo(body);
        assertThat(after.getChoices().get(3).getContentMarkdown()).isEqualTo("\\(\\frac{1}{2}\\)");
    }

    @Test
    void Word_수식이_되지_않으면_저장하고_확인_필요로_두고_고치면_사유가_사라진다() throws Exception {
        PandocTestSupport.pandocOrSkip(Path.of("build"));
        Problem p = saved(ProblemType.SHORT, "값을 구하시오.");
        mvc.perform(put("/api/problems/" + p.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit(p, "값 \\(\\frac{1}{2\\) 을 구하시오.", List.of(), "3", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failedMath.length()").value(1))
                .andExpect(jsonPath("$.problem.qualityStatus").value("CHECK"));
        problems.flush();
        Problem flagged = problems.findById(p.getId()).orElseThrow();
        mvc.perform(put("/api/problems/" + p.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit(flagged, "값 \\(\\frac{1}{2}\\) 을 구하시오.", List.of(), "3", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.failedMath").isEmpty())
                .andExpect(jsonPath("$.problem.qualityStatus").value("NORMAL"));
        assertThat(problems.findById(p.getId()).orElseThrow().getQualityStatus()).isEqualTo(QualityStatus.NORMAL);
    }

    @Test
    void 그_사이_다른_곳에서_고쳤으면_409() throws Exception {
        Problem p = saved(ProblemType.SHORT, "값을 구하시오.");
        Map<String, Object> req = Map.of("version", p.getVersion() + 1, "type", "SHORT", "bodyMarkdown", "새 본문",
                "choices", List.of(), "answerLater", true);
        mvc.perform(put("/api/problems/" + p.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isConflict());
        assertThat(problems.findById(p.getId()).orElseThrow().getBodyMarkdown()).isEqualTo("값을 구하시오.");
    }

    @Test
    void 객관식_정답이_보기_번호가_아니면_400() throws Exception {
        Problem p = saved(ProblemType.CHOICE, "옳은 것은?", "1", "2", "3", "4", "5");
        mvc.perform(put("/api/problems/" + p.getId()).contentType(MediaType.APPLICATION_JSON)
                        .content(edit(p, "옳은 것은?", List.of("1", "2", "3", "4", "5"), "3", null)))
                .andExpect(status().isBadRequest());
    }
}
