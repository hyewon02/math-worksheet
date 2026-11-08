package com.mathworksheet.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.mathworksheet.common.ApiException;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.usage.ApiCostRepository;
import com.mathworksheet.usage.CostLog;
import com.mathworksheet.usage.MonthLimit;
import com.mathworksheet.worksheet.repository.TemplateRepository;

/** 설정 화면(6-3): 학원 이름·월 한도, 다른 PC의 키 보기, 한도에 닿으면 멈춤, 형식 파일 올리기. 진짜 외부 호출 없음 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:settings;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class SettingsGeneralTest {

    static final RequestPostProcessor OTHER_PC = r -> {
        r.setRemoteAddr("192.168.0.20");
        return r;
    };

    @Autowired
    MockMvc mvc;

    @Autowired
    AppPaths paths;

    @Autowired
    CostLog costs;

    @Autowired
    ApiCostRepository costRows;

    @Autowired
    MonthLimit limit;

    @Autowired
    TemplateRepository templates;

    @BeforeEach
    @AfterEach
    void clean() throws Exception {
        Files.deleteIfExists(paths.settingsFile());
        costRows.deleteAll();
    }

    @Test
    void 학원_이름과_월_한도를_서버_PC에서_바꾸고_다른_PC에서는_보기만_한다() throws Exception {
        mvc.perform(get("/api/settings/general")).andExpect(jsonPath("$.academyName").value("테스트학원"))
                .andExpect(jsonPath("$.monthLimitWon").doesNotExist());

        mvc.perform(put("/api/settings/general").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"academyName\":\"예시수학\",\"monthLimitWon\":30000}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.academyName").value("예시수학"))
                .andExpect(jsonPath("$.monthLimitWon").value(30000));
        mvc.perform(get("/api/settings/general").with(OTHER_PC)).andExpect(jsonPath("$.academyName").value("예시수학"));
        mvc.perform(put("/api/settings/general").with(OTHER_PC).contentType(MediaType.APPLICATION_JSON)
                .content("{\"academyName\":\"x\"}")).andExpect(status().isForbidden());

        // 비우면 기본 이름, 한도 없음
        mvc.perform(put("/api/settings/general").contentType(MediaType.APPLICATION_JSON).content("{\"academyName\":\"\",\"monthLimitWon\":0}"))
                .andExpect(jsonPath("$.academyName").value("테스트학원")).andExpect(jsonPath("$.monthLimitWon").doesNotExist());
    }

    @Test
    void 다른_PC에서는_키가_있는지만_보이고_연결_시험은_할_수_없다() throws Exception {
        mvc.perform(put("/api/settings/keys").contentType(MediaType.APPLICATION_JSON).content("{\"llmApiKey\":\"test-llm-key-ABCD\"}"))
                .andExpect(jsonPath("$.local").value(true));

        mvc.perform(get("/api/settings/keys").with(OTHER_PC)).andExpect(jsonPath("$.llm").value("있음"))
                .andExpect(jsonPath("$.local").value(false));
        mvc.perform(post("/api/settings/keys/test").with(OTHER_PC)).andExpect(status().isForbidden());
    }

    @Test
    void 이번_달_요금이_한도에_닿으면_돈이_드는_새_작업을_막는다() throws Exception {
        mvc.perform(put("/api/settings/general").contentType(MediaType.APPLICATION_JSON).content("{\"monthLimitWon\":100}"));
        assertThat(limit.reached()).isNull();

        costs.ai("해설 요약", "claude-haiku-5-5", 1000, 100, 0.1);

        assertThat(limit.reached()).contains("한도(100원)");
        assertThatThrownBy(limit::check).isInstanceOf(ApiException.class);
        mvc.perform(post("/api/compose/variants").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"problemId\":1,\"count\":1}],\"exclude\":[]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("한도")));
    }

    @Test
    void 검사를_통과한_형식_파일만_올라가고_배치는_고른_형식을_따른다() throws Exception {
        Long base = templates.findAll().getFirst().getId();
        byte[] good = new ClassPathResource("worksheet/templates/naesin-2col.docx").getContentAsByteArray();

        mvc.perform(multipart("/api/templates").file(new MockMultipartFile("file", "우리학원.docx", null, good))
                        .param("name", "우리 학원 형식").param("baseId", base.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.template.name").value("우리 학원 형식"))
                .andExpect(jsonPath("$.template.builtIn").value(false));

        mvc.perform(multipart("/api/templates").file(new MockMultipartFile("file", "깨진.docx", null, "not a docx".getBytes()))
                .param("name", "깨진 형식").param("baseId", base.toString())).andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/templates").file(new MockMultipartFile("file", "한글.hwp", null, good))
                        .param("name", "한글").param("baseId", base.toString()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(".docx")));
    }
}
