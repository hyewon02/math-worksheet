package com.mathworksheet.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mathworksheet.ocr.service.OcrWorker;
import com.mathworksheet.split.MathpixFixture;

/** 검수 화면의 그림 넣기: 원본에서 잘라내기, 파일 올리기, 크기, 빼기, 누락 검사, 공통 지문 영역·그림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(PhotoToReviewScenarioTest.FakeEngineConfig.class)
class FigureScenarioTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    FakeOcrEngine engine;

    @Autowired
    OcrWorker worker;

    @Autowired
    com.mathworksheet.config.AppPaths paths;

    final ObjectMapper json = new ObjectMapper();

    /**
     * 테스트 DB는 실행마다 비어 문제 id가 다시 쓰이지만, 그림 파일은 build/test-data에 남는다. 남은 파일 때문에
     * "지운 그림 이름은 다시 쓰지 않는다" 규칙이 다른 이름을 고르지 않도록 테스트용 그림 폴더를 비우고 시작한다.
     */
    @org.junit.jupiter.api.BeforeEach
    void cleanFigures() throws Exception {
        java.nio.file.Path dir = paths.figures();
        if (java.nio.file.Files.exists(dir)) {
            try (var walk = java.nio.file.Files.walk(dir)) {
                for (java.nio.file.Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    if (!p.equals(dir)) {
                        java.nio.file.Files.deleteIfExists(p);
                    }
                }
            }
        }
    }

    /** 흰 바탕에 검은 사각형(그림)이 있는 사진. 사진마다 내용이 달라야 같은 사진으로 보지 않는다 */
    static byte[] photo(int width, int height, int boxX, int boxY, int boxW, int boxH) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.BLACK);
        g.fillRect(boxX, boxY, boxW, boxH);
        // 내용을 사진마다 다르게
        g.setColor(new Color(UUID.randomUUID().hashCode() & 0xFFFFFF));
        g.fillRect(0, 0, 3, 3);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    /** 사진 한 장을 OCR·나누기 확정까지 하고 문제 id들을 돌려준다 */
    List<Long> confirmed(byte[] photo, String ocrJson) throws Exception {
        engine.answer(new String(photo, StandardCharsets.ISO_8859_1), ocrJson);
        var upload = multipart("/api/batches/upload").file(new MockMultipartFile("files", "page.png", "image/png", photo));
        upload.param("textbook", "그림 교재").param("grade", "중1");
        long batchId = body(mvc.perform(upload).andExpect(status().isOk())).get("id").asLong();
        mvc.perform(post("/api/batches/{id}/ocr", batchId)).andExpect(jsonPath("$.started").value(true));
        worker.runPending(LocalDateTime.now());
        JsonNode split = body(mvc.perform(get("/api/batches/{id}/split", batchId)));
        ObjectNode confirm = json.createObjectNode().put("version", split.get("version").asLong()).put("ignoreUncovered", true);
        ArrayNode ids = confirm.putArray("imageIds");
        split.get("images").forEach(i -> ids.add(i.get("id").asLong()));
        JsonNode result = body(mvc.perform(post("/api/batches/{id}/split/confirm", batchId)
                .contentType(MediaType.APPLICATION_JSON).content(confirm.toString())).andExpect(status().isOk()));
        List<Long> problems = new ArrayList<>();
        result.get("problemIds").forEach(n -> problems.add(n.asLong()));
        return problems;
    }

    JsonNode review(long id) throws Exception {
        return body(mvc.perform(get("/api/review/problems/{id}", id)).andExpect(status().isOk()));
    }

    JsonNode crop(long id, long version, long imageId, int x, int y, int w, int h, boolean groupStem) throws Exception {
        ObjectNode req = json.createObjectNode().put("version", version).put("imageId", imageId).put("groupStem", groupStem);
        req.putObject("box").put("x", x).put("y", y).put("width", w).put("height", h);
        return body(mvc.perform(post("/api/review/problems/{id}/figures/crop", id).contentType(MediaType.APPLICATION_JSON)
                .content(req.toString())).andExpect(status().isOk()));
    }

    static BufferedImage image(byte[] bytes) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(bytes));
    }

    @Test
    void 추천_영역을_원본_해상도로_잘라_그림으로_넣고_문제_version을_올린다() throws Exception {
        byte[] photo = photo(1000, 1400, 150, 160, 300, 200);
        long id = confirmed(photo, MathpixFixture.page(1000, 1400)
                .text("\n1 그림에서 넓이를 구하시오.", 100, 100, 500, 30)
                .diagram(150, 160, 300, 200)
                .json()).get(0);

        JsonNode view = review(id);
        JsonNode hint = view.get("figures").get(0);
        assertThat(hint.get("box").get("width").asInt()).isEqualTo(300);
        long imageId = hint.get("imageId").asLong();
        long version = view.get("version").asLong();

        JsonNode added = crop(id, version, imageId, 150, 160, 300, 200, false);
        assertThat(added.get("marker").asText()).isEqualTo("p" + id + "_1");
        assertThat(added.get("displayWidth").asInt()).isEqualTo(50);
        assertThat(added.get("version").asLong()).isGreaterThan(version);

        byte[] png = mvc.perform(get(added.get("url").asText())).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        BufferedImage cut = image(png);
        assertThat(cut.getWidth()).isEqualTo(300);
        assertThat(cut.getHeight()).isEqualTo(200);
        assertThat(new Color(cut.getRGB(150, 100))).isEqualTo(Color.BLACK);

        // 옛 version으로는 다른 선생님 수정을 덮어쓰지 못한다
        ObjectNode stale = json.createObjectNode().put("version", version).put("imageId", imageId);
        stale.putObject("box").put("x", 0).put("y", 0).put("width", 50).put("height", 50);
        mvc.perform(post("/api/review/problems/{id}/figures/crop", id).contentType(MediaType.APPLICATION_JSON)
                .content(stale.toString())).andExpect(status().isConflict());

        JsonNode after = review(id);
        assertThat(after.get("attachedFigures").get(0).get("inBody").asBoolean()).isFalse();
        assertThat(after.get("notices").toString()).contains("본문에 없습니다");
    }

    @Test
    void 올린_큰_그림은_300dpi_기준으로_줄이고_크기를_바꾸거나_뺄_수_있다() throws Exception {
        long id = confirmed(photo(1000, 1400, 0, 0, 1, 1), MathpixFixture.page(1000, 1400)
                .text("\n1 그래프를 보고 답하시오.", 100, 100, 500, 30).json()).get(0);
        long version = review(id).get("version").asLong();

        var upload = multipart("/api/review/problems/{id}/figures/upload", id)
                .file(new MockMultipartFile("file", "graph.png", "image/png", photo(3000, 600, 10, 10, 100, 100)));
        upload.param("version", String.valueOf(version)).param("displayWidth", "80");
        JsonNode added = body(mvc.perform(upload).andExpect(status().isOk()));
        BufferedImage stored = image(mvc.perform(get(added.get("url").asText())).andReturn().getResponse().getContentAsByteArray());
        assertThat(stored.getWidth()).isEqualTo(FigureImages.MAX_WIDTH_PX);
        assertThat(stored.getHeight()).isEqualTo(Math.round(600.0 * FigureImages.MAX_WIDTH_PX / 3000));
        String marker = added.get("marker").asText();
        version = added.get("version").asLong();

        mvc.perform(patch("/api/review/problems/{id}/figures/{m}", id, marker).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": " + version + ", \"displayWidth\": 60}"))
                .andExpect(status().isBadRequest());
        version = body(mvc.perform(patch("/api/review/problems/{id}/figures/{m}", id, marker)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + version + ", \"displayWidth\": 100}"))
                .andExpect(jsonPath("$.displayWidth").value(100))).get("version").asLong();

        version = body(mvc.perform(delete("/api/review/problems/{id}/figures/{m}", id, marker)
                .param("version", String.valueOf(version))).andExpect(status().isOk())).get("version").asLong();
        assertThat(review(id).get("attachedFigures")).isEmpty();

        // 뺀 그림의 이름은 다시 쓰지 않는다(파일이 남아 저장된 문제지가 가리킬 수 있음)
        var again = multipart("/api/review/problems/{id}/figures/upload", id)
                .file(new MockMultipartFile("file", "graph.png", "image/png", photo(200, 100, 0, 0, 10, 10)));
        again.param("version", String.valueOf(version));
        assertThat(body(mvc.perform(again)).get("marker").asText()).isNotEqualTo(marker);

        var notImage = multipart("/api/review/problems/{id}/figures/upload", id)
                .file(new MockMultipartFile("file", "memo.png", "image/png", "그림 아님".getBytes(StandardCharsets.UTF_8)));
        notImage.param("version", String.valueOf(review(id).get("version").asLong()));
        mvc.perform(notImage).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(Matchers.containsString("JPG나 PNG")));
    }

    @Test
    void 본문의_그림_표시에_해당하는_그림이_없으면_검수_완료하지_않는다() throws Exception {
        long id = confirmed(photo(1000, 1400, 0, 0, 1, 1), MathpixFixture.page(1000, 1400)
                .text("\n1 값을 구하시오.", 100, 100, 500, 30).json()).get(0);
        long version = review(id).get("version").asLong();
        ObjectNode edit = json.createObjectNode().put("version", version).put("type", "SHORT")
                .put("bodyMarkdown", "값을 구하시오.\n\n[그림:p" + id + "_9]").put("answerLater", true);

        mvc.perform(post("/api/review/problems/{id}/complete", id).contentType(MediaType.APPLICATION_JSON)
                        .content(edit.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(Matchers.containsString("p" + id + "_9")));
    }

    @Test
    void 묶음_문제는_공통_지문_영역을_함께_보여주고_공통_그림을_넣을_수_있다() throws Exception {
        byte[] photo = photo(1000, 1400, 600, 60, 200, 100);
        List<Long> ids = confirmed(photo, MathpixFixture.page(1000, 1400)
                .text("[1~2] 다음 그래프를 보고 물음에 답하시오.", 100, 50, 450, 30)
                .text("\n1 기울기를 구하시오.", 100, 300, 500, 30)
                .text("\n2 절편을 구하시오.", 100, 450, 500, 30)
                .json());
        assertThat(ids).hasSize(2);

        JsonNode first = review(ids.get(0));
        assertThat(first.get("group").get("stemMarkdown").asText()).isEqualTo("다음 그래프를 보고 물음에 답하시오.");
        assertThat(first.get("regions")).extracting(r -> r.get("groupStem").asBoolean()).containsExactly(true, false);
        long imageId = first.get("regions").get(0).get("imageId").asLong();

        JsonNode added = crop(ids.get(0), first.get("version").asLong(), imageId, 600, 60, 200, 100, true);
        assertThat(added.get("marker").asText()).startsWith("g");
        assertThat(added.get("groupStem").asBoolean()).isTrue();

        // 공통 그림은 다른 하위 문제에서도 보인다
        JsonNode second = review(ids.get(1));
        assertThat(second.get("attachedFigures")).extracting(f -> f.get("marker").asText())
                .containsExactly(added.get("marker").asText());
    }
}
