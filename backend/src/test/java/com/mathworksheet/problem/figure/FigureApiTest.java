package com.mathworksheet.problem.figure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.TestFigures;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.problem.domain.Problem;
import com.mathworksheet.problem.repository.ProblemRepository;
import com.mathworksheet.problem.service.SampleProblemImporter;

/** 문제 그림 올리기·크기·빼기(문제 고치기 팝업용, 설계서 7장) */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class FigureApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    SampleProblemImporter importer;

    @Autowired
    ProblemRepository problems;

    @Autowired
    AppPaths paths;

    final ObjectMapper json = new ObjectMapper();

    Problem problem;

    @BeforeEach
    void setUp() {
        TestFigures.clean(paths);
        List<Long> ids = importer.importClasspath(SampleProblemImporter.SAMPLE_01);
        problem = problems.findAllById(ids).stream().filter(p -> p.getGroup() == null).findFirst().orElseThrow();
    }

    static byte[] png(int width, int height) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    ResultActions upload(byte[] bytes, String name, long version) throws Exception {
        return mvc.perform(multipart("/api/problems/{id}/figures", problem.getId())
                .file(new MockMultipartFile("file", name, MediaType.IMAGE_PNG_VALUE, bytes))
                .param("version", String.valueOf(version)));
    }

    @Test
    void 그림을_올리면_문제_이름의_그림이_생기고_문제_version이_오른다() throws Exception {
        long before = problem.getVersion();
        JsonNode r = body(upload(png(200, 100), "graph.png", before).andExpect(status().isOk()));

        String marker = r.get("marker").asText();
        assertThat(marker).startsWith("p" + problem.getId() + "_");
        assertThat(r.get("displayWidth").asInt()).isEqualTo(50);
        assertThat(r.get("version").asLong()).isGreaterThan(before);
        mvc.perform(get(r.get("url").asText())).andExpect(status().isOk());
    }

    @Test
    void 아주_큰_그림은_인쇄_최대_너비로_줄여_저장한다() throws Exception {
        JsonNode r = body(upload(png(3000, 600), "big.png", problem.getVersion()).andExpect(status().isOk()));

        byte[] stored = mvc.perform(get(r.get("url").asText())).andReturn().getResponse().getContentAsByteArray();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(stored));
        assertThat(image.getWidth()).isEqualTo(FigureImages.MAX_WIDTH_PX);
        assertThat(image.getHeight()).isEqualTo(Math.round(600.0 * FigureImages.MAX_WIDTH_PX / 3000));
    }

    @Test
    void HEIC_그림과_이미지가_아닌_파일은_거부한다() throws Exception {
        upload(png(10, 10), "photo.heic", problem.getVersion()).andExpect(status().isBadRequest());
        upload("글자".getBytes(StandardCharsets.UTF_8), "note.png", problem.getVersion()).andExpect(status().isBadRequest());
    }

    @Test
    void 크기를_바꾸고_빼면_그때마다_version이_오른다() throws Exception {
        JsonNode added = body(upload(png(200, 100), "a.png", problem.getVersion()));
        String marker = added.get("marker").asText();

        JsonNode resized = body(mvc.perform(patch("/api/problems/{id}/figures/{marker}", problem.getId(), marker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + added.get("version").asLong() + ",\"displayWidth\":80}"))
                .andExpect(status().isOk()));
        assertThat(resized.get("displayWidth").asInt()).isEqualTo(80);
        assertThat(resized.get("version").asLong()).isGreaterThan(added.get("version").asLong());

        mvc.perform(delete("/api/problems/{id}/figures/{marker}", problem.getId(), marker)
                        .param("version", resized.get("version").asText()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").isNumber());
        assertThat(problems.findById(problem.getId()).orElseThrow().getFigures())
                .noneMatch(f -> f.getMarker().equals(marker));
    }

    @Test
    void 정해진_크기가_아니거나_version이_다르면_거부한다() throws Exception {
        JsonNode added = body(upload(png(200, 100), "a.png", problem.getVersion()));
        String marker = added.get("marker").asText();

        mvc.perform(patch("/api/problems/{id}/figures/{marker}", problem.getId(), marker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":" + added.get("version").asLong() + ",\"displayWidth\":40}"))
                .andExpect(status().isBadRequest());
        upload(png(200, 100), "b.png", added.get("version").asLong() - 1).andExpect(status().isConflict());
    }
}
