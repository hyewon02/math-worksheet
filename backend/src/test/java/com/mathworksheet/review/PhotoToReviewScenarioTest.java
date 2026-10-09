package com.mathworksheet.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.ocr.OcrEngine;
import com.mathworksheet.ocr.OcrException;
import com.mathworksheet.ocr.service.OcrWorker;
import com.mathworksheet.split.MathpixFixture;
import com.mathworksheet.worksheet.PandocTestSupport;

/**
 * 사진 등록 → OCR 대기열 → 문제 나누기 → 검수까지 API로 이어서 확인한다(로드맵 3단계 백엔드).
 * OCR은 가짜 엔진이 사진 내용별로 정해 둔 응답을 돌려준다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(PhotoToReviewScenarioTest.FakeEngineConfig.class)
class PhotoToReviewScenarioTest {

    @TestConfiguration
    static class FakeEngineConfig {
        @Bean
        @Primary
        FakeOcrEngine fakeOcrEngine() {
            return new FakeOcrEngine();
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    FakeOcrEngine engine;

    @Autowired
    OcrWorker worker;

    @Autowired
    AppPaths paths;

    @Autowired
    OcrEngine activeEngine;

    final ObjectMapper json = new ObjectMapper();

    @TempDir
    Path temp;

    // ---------- 합성 사진 ----------

    /** 쪽 사진 1: 머리말, 객관식 04, 쪽 끝에서 잘린 05 */
    static String page1() {
        return MathpixFixture.page(1000, 1400)
                .text("단원 평가", 100, 20, 300, 30)
                .text("\n\n04 다음 중 가장 큰 수는?", 100, 100, 600, 30)
                .text("\n① 1 ② 2 ③ 3 ④ 4 ⑤ 5", 100, 140, 600, 30)
                .text("\n\n05 다음 식의 값을 구하는 앞부분", 100, 1300, 600, 30, 0.6)
                .json();
    }

    /** 쪽 사진 2: 05의 뒷부분, 06 */
    static String page2() {
        return MathpixFixture.page(1000, 1400)
                .text("뒷부분이다.", 100, 50, 300, 30)
                .text("\n\n06 각 ㄴㅁㄹㅇㅢ 크기는?", 100, 300, 600, 30)
                .json();
    }

    // ---------- 도움 ----------

    JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 사진 내용(글자)을 정해 올린다. 같은 내용은 같은 사진(SHA-256)이다 */
    JsonNode upload(String... namesAndContents) throws Exception {
        var request = multipart("/api/batches/upload");
        request.param("textbook", "테스트 교재").param("grade", "중2");
        for (int i = 0; i < namesAndContents.length; i += 2) {
            request.file(new MockMultipartFile("files", namesAndContents[i], "image/jpeg",
                    namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8)));
        }
        return body(mvc.perform(request).andExpect(status().isOk()));
    }

    long ocrAll(String... contentsAndResponses) throws Exception {
        String[] names = new String[contentsAndResponses.length];
        for (int i = 0; i < contentsAndResponses.length; i += 2) {
            engine.answer(contentsAndResponses[i], contentsAndResponses[i + 1]);
            names[i] = "p" + i + ".jpg";
            names[i + 1] = contentsAndResponses[i];
        }
        JsonNode batch = upload(names);
        long id = batch.get("id").asLong();
        mvc.perform(post("/api/batches/{id}/ocr", id)).andExpect(jsonPath("$.started").value(true));
        worker.runPending(LocalDateTime.now());
        return id;
    }

    static String unique(String name) {
        return name + "-" + UUID.randomUUID();
    }

    // ---------- 사진 등록·OCR ----------

    @Test
    void 테스트는_가짜_OCR_엔진을_쓴다() {
        assertThat(activeEngine).isSameAs(engine);
    }

    @Test
    void 사진을_등록하면_HEIC와_이미_등록한_사진은_빼고_파일명_순으로_넣는다() throws Exception {
        String a = unique("a");
        JsonNode batch = upload("IMG_10.jpg", unique("b"), "IMG_2.jpg", a, "IMG_3.HEIC", unique("c"));

        assertThat(batch.get("images")).extracting(n -> n.get("name").asText()).containsExactly("IMG_2.jpg", "IMG_10.jpg");
        assertThat(batch.get("images").get(0).get("ocrStatus").asText()).isEqualTo("NOT_STARTED");
        assertThat(batch.get("skipped").get(0).get("reason").asText()).contains("HEIC");
        assertThat(batch.get("estimate").get("newImages").asInt()).isEqualTo(2);

        // 같은 사진을 다시 올리면 등록하지 않는다(OCR 요금이 두 번 들지 않게)
        var again = multipart("/api/batches/upload")
                .file(new MockMultipartFile("files", "다른이름.jpg", "image/jpeg", a.getBytes(StandardCharsets.UTF_8)));
        again.param("textbook", "테스트 교재").param("grade", "중2");
        mvc.perform(again).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("이미 등록한 사진")));
    }

    @Test
    void OCR이_끝나면_원문을_저장하고_나누기_추천이_생긴다() throws Exception {
        long batchId = ocrAll(unique("p1"), page1(), unique("p2"), page2());

        JsonNode split = body(mvc.perform(get("/api/batches/{id}/split", batchId)).andExpect(status().isOk()));
        assertThat(split.get("images")).extracting(n -> n.get("ocrStatus").asText()).containsExactly("DONE", "DONE");
        // 사진1: 머리말(번호 없음), 04, 05 / 사진2: 번호 없는 앞부분, 06
        assertThat(split.get("items")).extracting(n -> n.get("number").asText(null))
                .containsExactly(null, "04", "05", null, "06");
        assertThat(split.get("items").get(3).get("warnings").toString()).contains("앞 사진에서 이어진");
        assertThat(split.get("items").get(1).get("preview").asText()).startsWith("다음 중 가장 큰 수는?");

        mvc.perform(get("/api/work-status"))
                .andExpect(jsonPath("$.ocr.done").value(org.hamcrest.Matchers.greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.splitPending[?(@.id == " + batchId + ")]").exists());
    }

    @Test
    void 일시_오류는_뒤에_다시_하고_키_오류는_실패_목록에_올라_사람이_다시_시도한다() throws Exception {
        String flaky = unique("flaky");
        String locked = unique("locked");
        engine.answer(flaky, new OcrException("Mathpix 서버 오류(503)", true, null), page2());
        engine.answer(locked, OcrException.keyProblem("Mathpix 키가 맞지 않습니다"));
        long batchId = upload("a.jpg", flaky, "b.jpg", locked).get("id").asLong();
        mvc.perform(post("/api/batches/{id}/ocr", batchId)).andExpect(status().isOk());

        worker.runPending(LocalDateTime.now());
        JsonNode batch = body(mvc.perform(get("/api/batches/{id}", batchId)));
        assertThat(batch.get("images").get(0).get("ocrStatus").asText()).isEqualTo("WAITING");
        assertThat(batch.get("images").get(1).get("ocrStatus").asText()).isEqualTo("FAILED");
        assertThat(batch.get("images").get(1).get("keyProblem").asBoolean()).isTrue();

        // 다시 할 시각이 지나면 처리된다
        worker.runPending(LocalDateTime.now().plusMinutes(1));
        batch = body(mvc.perform(get("/api/batches/{id}", batchId)));
        assertThat(batch.get("images").get(0).get("ocrStatus").asText()).isEqualTo("DONE");
        assertThat(batch.get("images").get(0).get("attempts").asInt()).isEqualTo(2);

        JsonNode failed = body(mvc.perform(get("/api/ocr/jobs")));
        long jobId = -1;
        for (JsonNode j : failed) {
            if (j.get("imageName").asText().equals("b.jpg") && j.get("batchId").asLong() == batchId) {
                jobId = j.get("id").asLong();
            }
        }
        mvc.perform(post("/api/ocr/jobs/{id}/retry", jobId)).andExpect(jsonPath("$.status").value("WAITING"));
    }

    @Test
    void 월_한도를_넘게_되면_OCR_시작_전에_확인을_받는다() throws Exception {
        Path settings = paths.settingsFile();
        Files.writeString(settings, "{\"monthlyLimitUsd\": 0.001}");
        try {
            long batchId = upload("a.jpg", unique("limit")).get("id").asLong();
            mvc.perform(post("/api/batches/{id}/ocr", batchId))
                    .andExpect(jsonPath("$.started").value(false))
                    .andExpect(jsonPath("$.needsConfirm").value(true));
            // 취소하면 등록만 남고, 최근 등록 목록이 시작 안 한 사진 수를 알려준다(나중에 시작할 수 있게)
            mvc.perform(get("/api/batches"))
                    .andExpect(jsonPath("$[?(@.id == " + batchId + ")].ocrNotStarted").value(1));
            mvc.perform(post("/api/batches/{id}/ocr", batchId).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"confirmOverLimit\": true}"))
                    .andExpect(jsonPath("$.started").value(true));
        } finally {
            Files.deleteIfExists(settings);
        }
    }

    @Test
    void 폴더_경로_등록은_서버_PC에서만_되고_경로에서_학년과_교재명을_읽는다() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("문제사진").resolve("중2").resolve("쎈 중2-1").resolve("1주"));
        Files.writeString(folder.resolve("a.jpg"), unique("folder"));
        Files.writeString(folder.resolve("b.HEIC"), "heic");
        String request = json.writeValueAsString(java.util.Map.of("folderPath", folder.toString()));

        mvc.perform(post("/api/batches/folder-check").contentType(MediaType.APPLICATION_JSON).content(request)
                        .with(r -> {
                            r.setRemoteAddr("192.168.0.20");
                            return r;
                        }))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/batches/folder-check").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.guess.grade").value("중2"))
                .andExpect(jsonPath("$.guess.textbook").value("쎈 중2-1"))
                .andExpect(jsonPath("$.images[0]").value("a.jpg"))
                .andExpect(jsonPath("$.skipped[0].name").value("b.HEIC"));
    }

    // ---------- 나누기 ----------

    @Test
    void 나누기를_고쳐_확정하면_합친_문제와_보기가_나뉜_검수_대기_문제가_생긴다() throws Exception {
        long batchId = ocrAll(unique("p1"), page1(), unique("p2"), page2());
        JsonNode split = body(mvc.perform(get("/api/batches/{id}/split", batchId)));
        long version = split.get("version").asLong();
        long image1 = split.get("images").get(0).get("id").asLong();
        long image2 = split.get("images").get(1).get("id").asLong();
        ArrayNode items = (ArrayNode) split.get("items");

        // 머리말 항목은 지우고, 05에 사진2의 앞부분을 합친다
        ArrayNode edited = json.createArrayNode();
        ObjectNode q04 = clean(items.get(1));
        ObjectNode q05 = clean(items.get(2));
        ((ArrayNode) q05.get("regions")).addAll((ArrayNode) items.get(3).get("regions"));
        edited.add(q04).add(q05).add(clean(items.get(4)));

        // 버전이 다르면 다른 선생님이 먼저 고친 것
        mvc.perform(put("/api/batches/{id}/split", batchId).contentType(MediaType.APPLICATION_JSON)
                        .content(saveBody(version + 1, edited)))
                .andExpect(status().isConflict());
        JsonNode saved = body(mvc.perform(put("/api/batches/{id}/split", batchId).contentType(MediaType.APPLICATION_JSON)
                .content(saveBody(version, edited))).andExpect(status().isOk()));
        long v2 = saved.get("version").asLong();
        assertThat(saved.get("images").get(0).get("uncovered").asInt()).isEqualTo(1);

        // 합친 문제가 있으니 사진2도 함께 확정해야 한다
        mvc.perform(post("/api/batches/{id}/split/confirm", batchId).contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody(v2, List.of(image1), true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("함께 확정")));
        // 머리말 줄이 어느 문제에도 안 들어갔다
        mvc.perform(post("/api/batches/{id}/split/confirm", batchId).contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody(v2, List.of(image1, image2), false)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("1개")));

        JsonNode confirmed = body(mvc.perform(post("/api/batches/{id}/split/confirm", batchId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(confirmBody(v2, List.of(image1, image2), true))).andExpect(status().isOk()));
        List<Long> ids = new ArrayList<>();
        confirmed.get("problemIds").forEach(n -> ids.add(n.asLong()));
        assertThat(ids).hasSize(3);
        assertThat(confirmed.get("split").get("items")).isEmpty();
        assertThat(confirmed.get("split").get("images").get(0).get("confirmed").asBoolean()).isTrue();

        JsonNode p04 = body(mvc.perform(get("/api/review/problems/{id}", ids.get(0))));
        assertThat(p04.get("status").asText()).isEqualTo("REVIEW_PENDING");
        assertThat(p04.get("type").asText()).isEqualTo("CHOICE");
        assertThat(p04.get("originalNumber").asText()).isEqualTo("04");
        assertThat(p04.get("textbook").asText()).isEqualTo("테스트 교재");
        assertThat(p04.get("bodyMarkdown").asText()).isEqualTo("다음 중 가장 큰 수는?");
        assertThat(p04.get("choices")).extracting(JsonNode::asText).containsExactly("1", "2", "3", "4", "5");

        JsonNode p05 = body(mvc.perform(get("/api/review/problems/{id}", ids.get(1))));
        assertThat(p05.get("bodyMarkdown").asText()).isEqualTo("다음 식의 값을 구하는 앞부분\n뒷부분이다.");
        assertThat(p05.get("regions")).hasSize(2);
        assertThat(p05.get("lowConfidence").get(0).get("text").asText()).isEqualTo("05 다음 식의 값을 구하는 앞부분");

        JsonNode p06 = body(mvc.perform(get("/api/review/problems/{id}", ids.get(2))));
        assertThat(p06.get("marks").get(0).get("reason").asText()).isEqualTo("SPLIT_JAMO");
    }

    @Test
    void 두_문제의_영역이_겹치면_확정하지_않는다() throws Exception {
        long batchId = ocrAll(unique("p2"), page2());
        JsonNode split = body(mvc.perform(get("/api/batches/{id}/split", batchId)));
        long imageId = split.get("images").get(0).get("id").asLong();
        ArrayNode items = json.createArrayNode();
        ObjectNode first = clean(split.get("items").get(0));
        ObjectNode second = clean(split.get("items").get(1));
        // 두 번째 문제 영역을 사진 전체로 넓힌다
        ((ArrayNode) second.get("regions")).removeAll().addObject()
                .put("imageId", imageId).put("x", 0).put("y", 0).put("width", 1000).put("height", 1400);
        items.add(first).add(second);
        long v = body(mvc.perform(put("/api/batches/{id}/split", batchId).contentType(MediaType.APPLICATION_JSON)
                .content(saveBody(split.get("version").asLong(), items)))).get("version").asLong();

        mvc.perform(post("/api/batches/{id}/split/confirm", batchId).contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody(v, List.of(imageId), true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("겹칩니다")));
    }

    // ---------- 검수 ----------

    /** 사진 한 장을 OCR·나누기 확정까지 하고 문제 id들을 돌려준다 */
    List<Long> confirmedProblems(String pageJson) throws Exception {
        long batchId = ocrAll(unique("page"), pageJson);
        JsonNode split = body(mvc.perform(get("/api/batches/{id}/split", batchId)));
        List<Long> images = new ArrayList<>();
        split.get("images").forEach(i -> images.add(i.get("id").asLong()));
        JsonNode confirmed = body(mvc.perform(post("/api/batches/{id}/split/confirm", batchId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(confirmBody(split.get("version").asLong(), images, true))).andExpect(status().isOk()));
        List<Long> ids = new ArrayList<>();
        confirmed.get("problemIds").forEach(n -> ids.add(n.asLong()));
        return ids;
    }

    @Test
    void 검수는_버전_충돌을_막고_정답을_요구하며_보류할_수_있다() throws Exception {
        String pageJson = MathpixFixture.page(1000, 1400)
                .text("\n7 가장 큰 수는?", 100, 100, 600, 30)
                .text("\n(1) 3 (2) 5 (3) 7\n(4) 9 (5) 11", 100, 140, 600, 60)
                .json();
        long id = confirmedProblems(pageJson).get(0);

        JsonNode view = body(mvc.perform(get("/api/review/problems/{id}", id)));
        assertThat(view.get("notices").toString()).contains("(1)~(5)를 보기 ①~⑤로 인식했습니다");
        long version = view.get("version").asLong();

        ObjectNode edit = json.createObjectNode()
                .put("version", version + 1).put("type", "CHOICE").put("bodyMarkdown", "가장 큰 수는?");
        edit.putArray("choices").add("3").add("5").add("7").add("9").add("11");
        mvc.perform(put("/api/review/problems/{id}", id).contentType(MediaType.APPLICATION_JSON).content(edit.toString()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("다른 분이 먼저 수정")));

        edit.put("version", version);
        mvc.perform(post("/api/review/problems/{id}/complete", id).contentType(MediaType.APPLICATION_JSON)
                        .content(edit.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("정답을 입력")));

        JsonNode held = body(mvc.perform(post("/api/review/problems/{id}/hold", id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": " + version + ", \"memo\": \"사진이 흐림\"}")).andExpect(status().isOk()));
        assertThat(held.get("status").asText()).isEqualTo("ON_HOLD");
        mvc.perform(get("/api/review/problems").param("status", "ON_HOLD"))
                .andExpect(jsonPath("$[?(@.id == " + id + ")].holdMemo").value("사진이 흐림"));
    }

    @Test
    void 검수_완료하면_시험_변환을_거쳐_문제은행에_들어가고_수식이_깨지면_담기를_막는다() throws Exception {
        PandocTestSupport.pandocOrSkip(paths.work());
        String pageJson = MathpixFixture.page(1000, 1400)
                .text("\n1 값을 구하시오.", 100, 100, 600, 30)
                .text("\n\n2 다른 값을 구하시오.", 100, 400, 600, 30)
                .json();
        List<Long> ids = confirmedProblems(pageJson);
        assumeTrue(ids.size() == 2);

        JsonNode good = complete(ids.get(0), "값 \\(\\frac{1}{2}\\)을 구하시오.", "\\(\\frac{1}{2}\\)");
        assertThat(good.get("status").asText()).isEqualTo("DONE");
        assertThat(good.get("nextId").asLong()).isEqualTo(ids.get(1));

        JsonNode broken = complete(ids.get(1), "값 \\(\\frac{1}{2\\)을 구하시오.", "3");
        assertThat(broken.get("status").asText()).isEqualTo("CONVERT_ERROR");
        assertThat(broken.get("failedMath").get(0).asText()).isEqualTo("\\frac{1}{2");

        JsonNode bank = body(mvc.perform(get("/api/problems").param("size", "100")));
        List<Long> inBank = new ArrayList<>();
        bank.get("content").forEach(n -> inBank.add(n.get("id").asLong()));
        assertThat(inBank).contains(ids.get(0)).doesNotContain(ids.get(1));

        JsonNode errorView = body(mvc.perform(get("/api/review/problems/{id}", ids.get(1))));
        assertThat(errorView.get("failedMath").get(0).asText()).isEqualTo("\\frac{1}{2");
    }

    JsonNode complete(long id, String body, String answer) throws Exception {
        long version = body(mvc.perform(get("/api/review/problems/{id}", id))).get("version").asLong();
        ObjectNode edit = json.createObjectNode().put("version", version).put("type", "SHORT")
                .put("bodyMarkdown", body).put("answer", answer);
        edit.putArray("tags").add("기출변형");
        return body(mvc.perform(post("/api/review/problems/{id}/complete", id).contentType(MediaType.APPLICATION_JSON)
                .content(edit.toString())).andExpect(status().isOk()));
    }

    // ---------- 요청 본문 ----------

    /** 화면 표시용 칸(preview, warnings …)을 뺀 저장용 항목 */
    ObjectNode clean(JsonNode item) {
        ObjectNode n = json.createObjectNode();
        n.put("key", item.get("key").asText());
        n.put("kind", item.get("kind").asText());
        if (!item.get("number").isNull()) {
            n.put("number", item.get("number").asText());
        }
        if (!item.get("groupKey").isNull()) {
            n.put("groupKey", item.get("groupKey").asText());
        }
        n.set("regions", item.get("regions").deepCopy());
        return n;
    }

    String saveBody(long version, ArrayNode items) {
        ObjectNode root = json.createObjectNode().put("version", version);
        root.putObject("draft").set("items", items);
        return root.toString();
    }

    String confirmBody(long version, List<Long> imageIds, boolean ignoreUncovered) {
        ObjectNode root = json.createObjectNode().put("version", version).put("ignoreUncovered", ignoreUncovered);
        ArrayNode ids = root.putArray("imageIds");
        imageIds.forEach(ids::add);
        return root.toString();
    }
}
