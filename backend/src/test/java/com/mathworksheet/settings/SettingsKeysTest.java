package com.mathworksheet.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.config.AppPaths;

/** 설정 화면의 API 키: 서버 PC에서만 바꾸고, 화면에는 끝 4자리만(가짜 키) */
@SpringBootTest
@AutoConfigureMockMvc
class SettingsKeysTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    AppPaths paths;

    @Autowired
    LlmCredentialsProvider llm;

    @AfterEach
    void clean() throws Exception {
        Files.deleteIfExists(paths.settingsFile());
    }

    @Test
    void 키를_저장하면_키_제공자가_읽고_화면에는_가려서_보인다() throws Exception {
        mvc.perform(put("/api/settings/keys").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"llmApiKey\":\"test-llm-key-ABCD\",\"mathpixAppId\":\"my-app\",\"mathpixAppKey\":\"test-mpx-9876\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.llm").value("••••ABCD"))
                .andExpect(jsonPath("$.mathpix").value(org.hamcrest.Matchers.endsWith("9876")))
                .andExpect(jsonPath("$.mathpixAppId").value("my-app"));
        assertThat(llm.get()).contains("test-llm-key-ABCD");
        String body = mvc.perform(get("/api/settings/keys")).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("test-llm-key").doesNotContain("test-mpx");

        // 빈 값은 그대로, "-"는 지움
        mvc.perform(put("/api/settings/keys").contentType(MediaType.APPLICATION_JSON).content("{\"llmApiKey\":\"-\"}"))
                .andExpect(jsonPath("$.llm").doesNotExist())
                .andExpect(jsonPath("$.mathpixAppId").value("my-app"));
    }

    @Test
    void 다른_PC에서는_키를_바꿀_수_없다() throws Exception {
        mvc.perform(put("/api/settings/keys").contentType(MediaType.APPLICATION_JSON).content("{\"llmApiKey\":\"x\"}")
                .with(r -> {
                    r.setRemoteAddr("192.168.0.20");
                    return r;
                })).andExpect(status().isForbidden());
    }
}
