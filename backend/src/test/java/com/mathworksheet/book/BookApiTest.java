package com.mathworksheet.book;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.book.service.BookImportService;
import com.mathworksheet.pdf.TestPdfs;

/** 책 등록 API: 올리기 → 상세(단원 표·예상 비용) → 단원 고치기 → 단원 확인 → 구역 확인 → 유형 확인 → 완료 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(BookFakes.class)
class BookApiTest {

    @TempDir
    Path dir;

    @Autowired
    MockMvc mvc;

    @Autowired
    BookImportService service;

    final ObjectMapper json = new ObjectMapper();

    JsonNode body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    MockMultipartFile pdf(String name) throws Exception {
        TestPdfs t = TestPdfs.create();
        t.page().text("Unit V Plane figures and solid figures", 100, 100);
        t.page().text("1 Find the angle of the polygon below", 100, 200);
        return new MockMultipartFile("files", name, "application/pdf", Files.readAllBytes(t.save(dir.resolve(name))));
    }

    @Test
    void 책을_올려서_단원_구역_유형을_확인하면_등록이_끝난다() throws Exception {
        long id = body(mvc.perform(multipart("/api/books").file(pdf("06 평면도형의 성질.pdf"))
                .param("title", "샘플 수학 1").param("kind", "TEXTBOOK").param("publisher", "API출판").param("grade", "1")
                .param("kinds", "PROBLEM")).andExpect(status().isCreated())).get("id").asLong();

        JsonNode detail = body(mvc.perform(get("/api/books/{id}", id))
                .andExpect(jsonPath("$.book.state").value("UNIT_CHECK"))
                .andExpect(jsonPath("$.units[0].name").value("평면도형의 성질"))
                .andExpect(jsonPath("$.pagesToConvert").value(2))
                .andExpect(jsonPath("$.estimatedDollars").value(0.01)));
        long unitId = detail.at("/units/0/id").asLong();
        long fileId = detail.at("/files/0/id").asLong();

        // 단원 표 고치기: 이름과 쪽 범위
        mvc.perform(put("/api/books/{id}/units/{u}", id, unitId).contentType(MediaType.APPLICATION_JSON).content(
                        "{\"name\":\"평면도형\",\"ranges\":[{\"bookFileId\":" + fileId + ",\"kind\":\"PROBLEM\",\"fromPage\":1,\"toPage\":2}]}"))
                .andExpect(jsonPath("$.units[0].name").value("평면도형"));
        mvc.perform(put("/api/books/{id}/units/{u}", id, unitId).contentType(MediaType.APPLICATION_JSON).content(
                        "{\"ranges\":[{\"bookFileId\":" + fileId + ",\"kind\":\"PROBLEM\",\"fromPage\":1,\"toPage\":9}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("쪽 범위")));

        mvc.perform(post("/api/books/{id}/confirm-units", id)).andExpect(jsonPath("$.book.state").value("CONVERT"));
        service.processNext();
        mvc.perform(get("/api/books/{id}", id)).andExpect(jsonPath("$.book.state").value("SECTION_CHECK"))
                .andExpect(jsonPath("$.sections[?(@.name == '중단원 마무리')].problemCount").value(2));

        mvc.perform(post("/api/books/{id}/confirm-sections", id).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(jsonPath("$.book.state").value("ANALYZE"));
        service.processNext();
        JsonNode typeCheck = body(mvc.perform(get("/api/books/{id}", id)).andExpect(jsonPath("$.book.state").value("TYPE_CHECK"))
                .andExpect(jsonPath("$.book.problems").value(2))
                .andExpect(jsonPath("$.types[0].name").value("다각형의 대각선"))
                .andExpect(jsonPath("$.checks[0].reasons[0]").exists()));
        long typeId = typeCheck.at("/types/0/id").asLong();

        mvc.perform(post("/api/books/{id}/confirm-types", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"edits\":{\"" + typeId + "\":{\"name\":\"다각형의 대각선의 개수\",\"representative\":true}}}"))
                .andExpect(jsonPath("$.book.state").value("DONE"))
                .andExpect(jsonPath("$.types[0].name").value("다각형의 대각선의 개수"))
                .andExpect(jsonPath("$.types[0].confirmed").value(true));
        mvc.perform(get("/api/books")).andExpect(jsonPath("$[0].title").value("샘플 수학 1"))
                .andExpect(jsonPath("$[0].publisher").value("API출판"));

        // 문제 고치기 팝업의 원본 쪽: 문제가 가리키는 쪽을 그림으로 준다
        JsonNode problem = body(mvc.perform(get("/api/problems")).andExpect(jsonPath("$.content[0].source.filePage").exists()))
                .at("/content/0");
        mvc.perform(get(problem.at("/source/imageUrl").asText()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(get("/api/book-files/{f}/pages/{p}", fileId, 99)).andExpect(status().isNotFound());
    }

    @Test
    void PDF가_아니거나_종류가_빠지면_받지_않는다() throws Exception {
        MockMultipartFile text = new MockMultipartFile("files", "a.txt", "text/plain", "x".getBytes());
        mvc.perform(multipart("/api/books").file(text).param("title", "x").param("kind", "TEXTBOOK").param("grade", "1")
                .param("kinds", "PROBLEM")).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/books").file(pdf("a.pdf")).param("title", "x").param("kind", "TEXTBOOK").param("grade", "1")
                .param("kinds", "PROBLEM", "ANSWER")).andExpect(status().isBadRequest());
    }

    @Test
    void 표준_단원은_학년별로_중단원과_소단원을_준다() throws Exception {
        mvc.perform(get("/api/standard-units").param("grade", "1"))
                .andExpect(jsonPath("$[0].level").value("MID"))
                .andExpect(jsonPath("$[1].level").value("SMALL"));
    }
}
