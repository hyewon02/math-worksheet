package com.mathworksheet.problem;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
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
import com.mathworksheet.problem.domain.ReviewStatus;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.service.ProblemLifecycleService;
import com.mathworksheet.problem.service.SampleProblemImporter;
import com.mathworksheet.storage.ImageStorage;

/** 복제해서 변형, 휴지통(삭제·복구·30일 뒤 정리)(설계서 6장) */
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
    void 복제해서_변형하면_원본을_가리키는_검수_대기_문제가_생기고_정답은_비운다() throws Exception {
        Problem origin = byNumber("1108");
        long id = body(mvc.perform(post("/api/problems/{id}/variant", origin.getId())).andExpect(status().isCreated()))
                .get("id").asLong();

        Problem copy = problems.findById(id).orElseThrow();
        assertThat(copy.getOriginProblemId()).isEqualTo(origin.getId());
        assertThat(copy.getReviewStatus()).isEqualTo(ReviewStatus.REVIEW_PENDING);
        assertThat(copy.getAnswer()).isNull();
        assertThat(copy.getChoices()).extracting(c -> c.getContentMarkdown())
                .containsExactlyElementsOf(origin.getChoices().stream().map(c -> c.getContentMarkdown()).toList());
        assertThat(copy.getTags()).extracting(t -> t.getName()).containsExactly("이차함수");

        // 그림은 새 이름의 파일로 복사되고, 본문의 그림 표시만 새 이름으로 바뀐다(나머지 글자는 그대로)
        String marker = copy.getFigures().get(0).getMarker();
        assertThat(marker).isEqualTo("p" + id + "_1");
        assertThat(Files.exists(storage.resolve(copy.getFigures().get(0).getFilePath()))).isTrue();
        assertThat(copy.getBodyMarkdown()).isEqualTo(origin.getBodyMarkdown().replace("[그림:sample-01-fig1]", "[그림:" + marker + "]"));

        // 원본은 그대로 문제은행에 있다
        assertThat(problems.findById(origin.getId()).orElseThrow().getBodyMarkdown()).contains("[그림:sample-01-fig1]");
        assertThat(problems.findById(origin.getId()).orElseThrow().isInBank()).isTrue();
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
    void 지운_문제는_휴지통으로_가서_문제은행에_안_보이고_복구할_수_있다() throws Exception {
        long id = byNumber("1108").getId();

        mvc.perform(delete("/api/problems/{id}", id).with(r -> {
            r.setRemoteAddr("192.168.0.20");
            return r;
        })).andExpect(status().isForbidden());

        mvc.perform(delete("/api/problems/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/problems").param("size", "100")).andExpect(jsonPath("$.totalElements").value(11));
        mvc.perform(get("/api/trash")).andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].originalNumber").value("1108"));

        mvc.perform(post("/api/problems/{id}/restore", id)).andExpect(status().isNoContent());
        mvc.perform(get("/api/problems").param("size", "100")).andExpect(jsonPath("$.totalElements").value(12));
    }

    @Test
    void 휴지통에서_30일이_지나면_실제로_지우고_담긴_문제지는_스냅샷으로_남는다() throws Exception {
        Problem origin = byNumber("1108");
        long variantId = body(mvc.perform(post("/api/problems/{id}/variant", origin.getId()))).get("id").asLong();

        long templateId = body(mvc.perform(get("/api/templates"))).get(0).get("id").asLong();
        String request = "{\"title\": \"휴지통 확인\", \"templateId\": " + templateId + ", \"items\": [{\"problemId\": "
                + origin.getId() + "}]}";
        long worksheetId = body(mvc.perform(post("/api/worksheets").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())).get("id").asLong();

        origin.moveToTrash(LocalDateTime.now().minusDays(31));
        problems.flush();
        assertThat(lifecycle.purge()).isGreaterThanOrEqualTo(1);

        assertThat(problems.findById(origin.getId())).isEmpty();
        // 변형 문제는 남고 원본 표시만 끊긴다
        assertThat(problems.findById(variantId).orElseThrow().getOriginProblemId()).isNull();
        // 문제지는 스냅샷으로 그대로 보인다
        mvc.perform(get("/api/worksheets/{id}", worksheetId))
                .andExpect(jsonPath("$.items[0].problemDeleted").value(true))
                .andExpect(jsonPath("$.items[0].snapshot.bodyMarkdown").value(origin.getBodyMarkdown()));
    }

    @Test
    void 지운_지_30일이_안_된_문제는_정리하지_않는다() {
        Problem p = byNumber("1203");
        p.moveToTrash(LocalDateTime.now().minusDays(29));
        problems.flush();

        lifecycle.purge();

        assertThat(problems.findById(p.getId())).isPresent();
    }
}
