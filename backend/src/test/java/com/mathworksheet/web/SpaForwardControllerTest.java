package com.mathworksheet.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class SpaForwardControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void 화면_경로는_새로고침해도_첫_화면으로_넘긴다() throws Exception {
        mvc.perform(get("/review/split/3")).andExpect(forwardedUrl("/index.html"));
        mvc.perform(get("/upload")).andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void 화면_빌드_파일_경로는_첫_화면으로_넘기지_않는다() throws Exception {
        // 없는 파일이면 404여야 한다(index.html을 돌려주면 브라우저가 스크립트 대신 HTML을 받아 화면이 비어 보인다)
        mvc.perform(get("/assets/없는파일")).andExpect(status().isNotFound());
    }
}
