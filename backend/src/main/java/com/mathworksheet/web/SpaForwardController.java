package com.mathworksheet.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * React 라우터 경로(/bank, /review/split/3 등)를 새로고침해도 index.html을 돌려준다.
 * /api와 화면 빌드 파일(/assets/…), 파일 경로(점이 있는 경로)는 대상이 아니다.
 * (/assets를 빼지 않으면 /assets/index.js 요청까지 index.html로 돌아가 화면이 비어 보인다)
 */
@Controller
public class SpaForwardController {

    @GetMapping({"/{path:^(?!api$|assets$)[^.]*}", "/{path:^(?!api$|assets$)[^.]*}/**"})
    public String forward() {
        return "forward:/index.html";
    }
}
