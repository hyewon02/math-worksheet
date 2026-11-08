package com.mathworksheet.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.domain.QualityStatus;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.service.ProblemLifecycleService;
import com.mathworksheet.problem.service.SampleProblemImporter;
import com.mathworksheet.storage.ImageStorage;

/** 복제해서 변형, 품질 상태(제외·다시 쓰기·이상 없음)(설계서 5·6장) */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProblemLifecycleTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SampleProblemImporter importer;

    @Autowired
    ProblemRepository problems;

    @Autowired
    ProblemLifecycleService lifecycle;

    @Autowired
    ImageStorage storage;

    final ObjectMapper json = new ObjectMapper();

    List<Long> ids;

    @Autowired
    com.mathworksheet.config.AppPaths paths;

    @BeforeEach
    void setUp() {
        // 남은 그림 파일 때문에 변형 문제의 그림 이름이 달라지지 않게(TestFigures 참고)
        com.mathworksheet.TestFigures.clean(paths);
        ids = importer.importClasspath(SampleProblemImporter.SAMPLE_01);
    }

    Problem byNumber(String number) {
        return problems.findAllById(ids).stream().filter(p -> number.equals(p.getOriginalNumber())).findFirst().orElseThrow();
    }

    JsonNode body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void 복제해서_변형하면_원본을_가리키는_확인_필요_문제가_생기고_정답은_비운다() throws Exception {
        Problem origin = byNumber("1108");
        long id = body(mvc.perform(post("/api/problems/{id}/variant", origin.getId())).andExpect(status().isCreated()))
                .get("id").asLong();

        Problem copy = problems.findById(id).orElseThrow();
        assertThat(copy.getOriginProblemId()).isEqualTo(origin.getId());
        assertThat(copy.getQualityStatus()).isEqualTo(QualityStatus.CHECK);
        assertThat(copy.qualityReasonList()).containsExactly("선생님 변형: 정답을 새로 넣어 주세요");
        assertThat(copy.getAnswer()).isNull();
        assertThat(copy.getChoices()).extracting(c -> c.getContentMarkdown())
                .containsExactlyElementsOf(origin.getChoices().stream().map(c -> c.getContentMarkdown()).toList());

        // 그림은 새 이름의 파일로 복사되고, 본문의 그림 표시만 새 이름으로 바뀐다(나머지 글자는 그대로)
        String marker = copy.getFigures().get(0).getMarker();
        assertThat(marker).isEqualTo("p" + id + "_1");
        assertThat(Files.exists(storage.resolve(copy.getFigures().get(0).getFilePath()))).isTrue();
        assertThat(copy.getBodyMarkdown()).isEqualTo(origin.getBodyMarkdown().replace("[그림:sample-01-fig1]", "[그림:" + marker + "]"));

        // 원본은 그대로 문제은행에 있다
        assertThat(problems.findById(origin.getId()).orElseThrow().getBodyMarkdown()).contains("[그림:sample-01-fig1]");
        assertThat(problems.findById(origin.getId()).orElseThrow().isUsable()).isTrue();
    }

    @Test
    void 묶음_문제를_변형하면_공통_지문도_복사한다() throws Exception {
        Problem origin = byNumber("1110");
        long id = body(mvc.perform(post("/api/problems/{id}/variant", origin.getId()))).get("id").asLong();

        Problem copy = problems.findById(id).orElseThrow();
        assertThat(copy.getGroup()).isNotNull();
        assertThat(copy.getGroup().getId()).isNotEqualTo(origin.getGroup().getId());
        assertThat(copy.getGroup().getStemMarkdown()).isEqualTo(origin.getGroup().getStemMarkdown());
    }

    @Test
    void 제외한_문제는_문제은행에_안_보이고_다시_쓰기로_되돌린다() throws Exception {
        long id = byNumber("1108").getId();

        mvc.perform(post("/api/problems/{id}/exclude", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/problems").param("size", "100")).andExpect(jsonPath("$.totalElements").value(11));
        mvc.perform(get("/api/problems").param("status", "EXCLUDED")).andExpect(jsonPath("$.content[0].id").value(id));

        mvc.perform(post("/api/problems/{id}/reuse", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/problems").param("size", "100")).andExpect(jsonPath("$.totalElements").value(12));
    }

    @Test
    void 제외해도_지우지_않아_담긴_문제지와_변형의_원본_연결이_남는다() throws Exception {
        Problem origin = byNumber("1108");
        long variantId = body(mvc.perform(post("/api/problems/{id}/variant", origin.getId()))).get("id").asLong();
        long templateId = body(mvc.perform(get("/api/templates"))).get(0).get("id").asLong();
        String request = "{\"title\": \"제외 확인\", \"templateId\": " + templateId + ", \"items\": [{\"problemId\": "
                + origin.getId() + "}]}";
        long worksheetId = body(mvc.perform(post("/api/worksheets").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())).get("id").asLong();

        mvc.perform(post("/api/problems/{id}/exclude", origin.getId())).andExpect(status().isNoContent());

        assertThat(problems.findById(variantId).orElseThrow().getOriginProblemId()).isEqualTo(origin.getId());
        mvc.perform(get("/api/worksheets/{id}", worksheetId))
                .andExpect(jsonPath("$.items[0].problemDeleted").value(true))
                .andExpect(jsonPath("$.items[0].snapshot.bodyMarkdown").value(origin.getBodyMarkdown()));
    }

    @Test
    void 이상_없음은_확인_필요_사유를_지우고_제외한_문제에는_쓸_수_없다() throws Exception {
        Problem p = byNumber("1203");
        p.flag("정답을 못 찾음");
        problems.flush();
        assertThat(p.getQualityStatus()).isEqualTo(QualityStatus.CHECK);

        mvc.perform(post("/api/problems/{id}/ok", p.getId())).andExpect(status().isNoContent());
        Problem after = problems.findById(p.getId()).orElseThrow();
        assertThat(after.getQualityStatus()).isEqualTo(QualityStatus.NORMAL);
        assertThat(after.qualityReasonList()).isEmpty();

        mvc.perform(post("/api/problems/{id}/exclude", p.getId())).andExpect(status().isNoContent());
        mvc.perform(post("/api/problems/{id}/ok", p.getId())).andExpect(status().isBadRequest());
    }

    String splitRequest(Problem p, String first, String second) throws Exception {
        return json.writeValueAsString(java.util.Map.of("version", p.getVersion(), "first", first, "second", second));
    }

    @Test
    void 나누면_글자는_그대로_두_문제가_되고_뒤_문제는_정답을_비운_채_확인_필요가_된다() throws Exception {
        Problem p = problems.findAllById(ids).stream().filter(x -> x.getGroup() == null && x.getChoices().isEmpty()).findFirst().orElseThrow();
        p.flag(com.mathworksheet.problem.quality.ProblemChecks.MERGED);
        p.setExplanationSource("(1) 풀이 원문");
        p.setAnswerSource(null, 25);
        problems.flush();
        String body = p.getBodyMarkdown();
        int at = body.length() / 2;
        // 수식 가운데가 되어도 저장 글자만 나뉜다: 이 테스트는 자리 나누기만 본다
        long id = body(mvc.perform(post("/api/problems/{id}/split", p.getId()).contentType(MediaType.APPLICATION_JSON)
                .content(splitRequest(p, body.substring(0, at), body.substring(at)))).andExpect(status().isCreated())).get("id").asLong();
        problems.flush();

        Problem after = problems.findById(p.getId()).orElseThrow();
        Problem second = problems.findById(id).orElseThrow();
        assertThat(after.getBodyMarkdown()).isEqualTo(body.substring(0, at).strip());
        assertThat(second.getBodyMarkdown()).isEqualTo(body.substring(at).strip());
        assertThat(after.qualityReasonList()).doesNotContain(com.mathworksheet.problem.quality.ProblemChecks.MERGED);
        assertThat(second.getAnswer()).isNull();
        assertThat(second.getQualityStatus()).isEqualTo(QualityStatus.CHECK);
        assertThat(second.getPage()).isEqualTo(after.getPage());
        // 뒤 문제도 고치기 창에서 정답지를 볼 수 있다(11-08)
        assertThat(second.getExplanationSource()).isEqualTo("(1) 풀이 원문");
        assertThat(second.getAnswerFilePage()).isEqualTo(25);
    }

    @Test
    void 뒷부분의_그림은_새_문제로_옮긴다() throws Exception {
        Problem p = problems.findAllById(ids).stream().filter(x -> x.getGroup() == null && !x.getFigures().isEmpty()
                && x.getBodyMarkdown().indexOf("[그림:") > 0).findFirst().orElseThrow();
        String body = p.getBodyMarkdown();
        int at = body.indexOf("[그림:");
        long id = body(mvc.perform(post("/api/problems/{id}/split", p.getId()).contentType(MediaType.APPLICATION_JSON)
                .content(splitRequest(p, body.substring(0, at), body.substring(at)))).andExpect(status().isCreated())).get("id").asLong();
        problems.flush();

        Problem second = problems.findById(id).orElseThrow();
        assertThat(problems.findById(p.getId()).orElseThrow().getFigures()).isEmpty();
        assertThat(second.getFigures()).isNotEmpty();
        assertThat(second.getBodyMarkdown()).contains("[그림:" + second.getFigures().get(0).getMarker() + "]");
    }

    @Test
    void 본문이_바뀌었거나_한쪽이_비면_나누지_않는다() throws Exception {
        Problem p = byNumber("1203");
        String body = p.getBodyMarkdown();
        mvc.perform(post("/api/problems/{id}/split", p.getId()).contentType(MediaType.APPLICATION_JSON)
                .content(splitRequest(p, "다른 글자", body))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/problems/{id}/split", p.getId()).contentType(MediaType.APPLICATION_JSON)
                .content(splitRequest(p, "", body))).andExpect(status().isBadRequest());
    }

    @Test
    void 칩_숫자는_다른_조건을_유지하고_품질_상태별로_센다() throws Exception {
        Problem p = byNumber("1203");
        p.flag("확인 사유");
        problems.flush();
        String textbook = p.getTextbook();
        JsonNode all = body(mvc.perform(get("/api/problems/facets").param("textbook", textbook)).andExpect(status().isOk()));
        assertThat(all.get("check").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(all.get("total").asLong()).isGreaterThanOrEqualTo(all.get("check").asLong());
        JsonNode onlyCheck = body(mvc.perform(get("/api/problems/facets").param("textbook", textbook).param("status", "CHECK")));
        assertThat(onlyCheck.get("total").asLong()).isEqualTo(all.get("total").asLong());
        long byType = 0;
        for (JsonNode n : onlyCheck.get("types")) {
            byType += n.asLong();
        }
        assertThat(byType).isEqualTo(all.get("check").asLong());
    }

    @Test
    void 표시_보정은_저장_본문을_바꾸지_않고_본문을_고치면_사라진다() {
        Problem p = byNumber("1203");
        String body = p.getBodyMarkdown();
        p.setDisplayEdits(List.of(new com.mathworksheet.problem.quality.DisplayEdits.Edit(0, 0, "□")));
        assertThat(p.getBodyMarkdown()).isEqualTo(body);
        assertThat(p.displayMarkdown()).isEqualTo("□" + body);

        p.edit(p.getType(), body + " 고침", p.getChoices().stream().map(c -> c.getContentMarkdown()).toList(), p.getPage());
        assertThat(p.displayMarkdown()).isNull();
    }

    @Test
    void 범위를_벗어난_표시_보정은_적용하지_않는다() {
        Problem p = byNumber("1203");
        p.setDisplayEdits(List.of(new com.mathworksheet.problem.quality.DisplayEdits.Edit(0, 1, "다른 글자")));
        assertThat(p.displayMarkdown()).isNull();
    }
}
