package com.mathworksheet.worksheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.worksheet.pandoc.PandocRunner;

/**
 * 보기 배치 판정(Lua 필터): 보기 하나가 번호와 내용으로 갈라지지 않도록, 가장 긴 보기의 실제 너비로 한 줄 개수(5/3/1)를 정한다.
 * 수식 너비는 Word가 그린 결과를 PDF에서 잰 값(10-31)에 맞췄다. Word는 글자와 수식 사이에서 항상 줄을 바꿀 수 있어
 * 넓이를 적게 재면 "③"만 줄 끝에 남고 수식이 다음 줄로 간다.
 */
class ChoicesLayoutTest {

    @TempDir
    Path dir;

    PandocRunner pandoc;

    @BeforeEach
    void setUp() {
        pandoc = PandocTestSupport.pandocOrSkip(dir);
    }

    @Test
    void 곱셈_기호가_든_수식_보기는_실제_너비로_재서_한_줄_3개로_놓는다() throws Exception {
        // sample-03 3번: 예전에는 \times를 0칸으로 세어 한 줄 5개로 놓았고 Word에서 ③ 보기가 번호와 수식으로 갈라졌다
        assertThat(layout("\\(2\\times3\\times10\\)", "\\(2^{2}\\times15\\)", "\\(2^{2}\\times3\\times5\\)",
                "\\(2\\times3^{2}\\times5\\)", "\\(2^{3}\\times3\\times5\\)"))
                .containsExactly("Choices3", "Choices3");
    }

    @Test
    void 짧은_수식_보기는_한_줄_5개로_놓는다() throws Exception {
        assertThat(layout("\\(-4\\)", "\\(-3\\)", "\\(\\dfrac{1}{3}\\)", "\\(\\sqrt{5}\\)", "\\(60^{\\circ}\\)"))
                .containsExactly("Choices5");
    }

    @Test
    void 한_칸을_넘는_식은_한_줄에_하나씩_놓는다() throws Exception {
        assertThat(layout("\\(x^{2}-4x+3=0\\)", "\\(2\\)", "\\(3\\)", "\\(4\\)", "\\(5\\)"))
                .containsExactly("Choices1", "Choices1", "Choices1", "Choices1", "Choices1");
    }

    @Test
    void 이항_연산과_부호를_구분해_잰다() throws Exception {
        // "-4"(부호)는 짧아 5개, "a-4b+c"(이항 연산 둘)는 3개 칸에 들어간다
        assertThat(layout("\\(-4\\)", "\\(-5\\)", "\\(-6\\)", "\\(-7\\)", "\\(-8\\)")).containsExactly("Choices5");
        assertThat(layout("\\(a-4b+c\\)", "\\(1\\)", "\\(2\\)", "\\(3\\)", "\\(4\\)")).containsExactly("Choices3", "Choices3");
    }

    /** 보기들을 원고로 만들어 형식 설정(5/10)으로 Lua 필터를 돌리고, 나온 보기 단락 스타일 목록을 돌려준다 */
    private List<String> layout(String... choices) throws Exception {
        StringBuilder md = new StringBuilder("::: {.problem num=\"1\" type=\"choice\" space=\"1cm\"}\n물음\n\n::: choices\n");
        String[] marks = {"①", "②", "③", "④", "⑤"};
        for (int i = 0; i < choices.length; i++) {
            md.append(marks[i]).append(' ').append(choices[i]).append('\n');
        }
        md.append(":::\n:::\n");
        Path file = Files.writeString(dir.resolve("choices.md"), md.toString());
        LuaFilters filters = LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters"));
        List<String> args = new ArrayList<>(List.of("-f", WorksheetRenderer.MANUSCRIPT_FORMAT));
        args.addAll(filters.pandocArguments());
        args.addAll(List.of("-M", "choices5-max=5", "-M", "choices3-max=10", "-t", "json", file.toString()));
        JsonNode ast = new ObjectMapper().readTree(pandoc.run(args, dir));
        List<String> styles = new ArrayList<>();
        for (JsonNode block : ast.path("blocks")) {
            if ("Div".equals(block.path("t").asText())) {
                for (JsonNode kv : block.path("c").get(0).get(2)) {
                    if ("custom-style".equals(kv.get(0).asText()) && kv.get(1).asText().startsWith("Choices")) {
                        styles.add(kv.get(1).asText());
                    }
                }
            }
        }
        return styles;
    }
}
