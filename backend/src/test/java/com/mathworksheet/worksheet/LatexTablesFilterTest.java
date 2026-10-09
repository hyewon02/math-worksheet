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
 * 표 변환 필터(worksheet/filters/latex-tables.lua): 본문의 LaTeX 표만 Word 표(Table 블록)로 바꾸고,
 * 바꿀 수 없는 것은 raw로 남겨 역변환 비교가 잡게 한다(설계서 9장 "표" 1).
 */
class LatexTablesFilterTest {

    @TempDir
    Path dir;

    PandocRunner pandoc;

    @BeforeEach
    void setUp() {
        pandoc = PandocTestSupport.pandocOrSkip(dir);
    }

    @Test
    void tabular_덩어리가_표가_되고_칸_글자와_수식은_그대로다() throws Exception {
        List<JsonNode> blocks = blocks("""
                다음 표를 보고 답하시오.

                \\begin{tabular}[t]{|l|l|l|}
                \\hline \\(x\\) & \\(-1\\) & 0 \\\\
                \\hline y & －2 & \\\\
                \\hline
                \\end{tabular}
                """);

        assertThat(types(blocks)).containsExactly("Para", "Table");
        String table = blocks.get(1).toString();
        assertThat(table).contains("\"Math\"", "\"x\"", "\"-1\"", "\"0\"", "\"y\"", "\"－2\"");
        assertThat(table).doesNotContain("RawInline", "RawBlock");
    }

    @Test
    void 칸_합치기는_합친_칸으로_바뀐다() throws Exception {
        List<JsonNode> blocks = blocks("""
                \\begin{tabular}[t]{|l|l|l|}
                \\hline 줄기 & \\multicolumn{2}{|c|}{잎} \\\\
                \\hline 1 & 2 & 3 \\\\
                \\hline
                \\end{tabular}
                """);

        assertThat(types(blocks)).containsExactly("Table");
        // Cell = [속성, 정렬, 행 수, 열 수, 내용]: "잎" 칸은 2열을 합친다
        assertThat(blocks.get(0).toString()).contains("\"잎\"").contains(",1,2,[");
    }

    @Test
    void table_환경의_제목은_표_제목이_되고_글자_없는_배치_명령만_버린다() throws Exception {
        List<JsonNode> blocks = blocks("""
                \\begin{table}
                \\captionsetup{labelformat=empty}
                \\centering
                \\caption{음료 판매량}
                \\begin{tabular}[t]{|l|l|}
                \\hline 우유 & 34 \\\\
                \\hline
                \\end{tabular}
                \\end{table}
                """);

        assertThat(types(blocks)).containsExactly("Table");
        JsonNode caption = blocks.get(0).path("c").get(1);
        assertThat(caption.toString()).contains("음료", "판매량");
        assertThat(blocks.get(0).toString()).doesNotContain("captionsetup", "centering");
    }

    @Test
    void 글줄_중간에_붙은_표도_표가_된다() throws Exception {
        // markdown 읽기가 앞 글자 / 표(RawBlock) / 뒤 글자로 먼저 나눈다
        List<JsonNode> blocks = blocks("""
                앞 글자 \\begin{tabular}{|c|c|} \\hline a & b \\\\ \\hline \\end{tabular} 뒤 글자
                """);

        assertThat(types(blocks)).containsExactly("Plain", "Table", "Para");
        assertThat(blocks.get(0).toString()).contains("앞");
        assertThat(blocks.get(2).toString()).contains("뒤");
    }

    @Test
    void 단락_안의_RawInline_표는_단락을_나눠_표를_꺼낸다() throws Exception {
        String nativeAst = """
                [ Para [ Str "앞" , Space
                       , RawInline (Format "tex") "\\\\begin{tabular}{|c|} \\\\hline a \\\\\\\\ \\\\hline \\\\end{tabular}"
                       , Space , Str "뒤" ] ]
                """;

        List<JsonNode> blocks = blocks(nativeAst, "native");

        assertThat(types(blocks)).containsExactly("Para", "Table", "Para");
        assertThat(blocks.get(0).toString()).contains("앞").doesNotContain("Space");
        assertThat(blocks.get(2).toString()).contains("뒤").doesNotContain("Space");
    }

    @Test
    void 표가_아닌_LaTeX_덩어리는_건드리지_않는다() throws Exception {
        List<JsonNode> blocks = blocks("""
                \\begin{center}가운데\\end{center}
                """);

        assertThat(types(blocks)).containsExactly("RawBlock");
    }

    @Test
    void 이스케이프되지_않은_퍼센트가_있으면_글자가_사라지지_않게_바꾸지_않는다() throws Exception {
        // LaTeX에서 %는 줄 끝까지 주석이라 "할인"이 조용히 사라진다. raw로 남겨 역변환 비교가 잡게 한다.
        List<JsonNode> blocks = blocks("""
                \\begin{tabular}{|c|c|}
                \\hline 10% 할인 & 20\\% \\\\
                \\hline
                \\end{tabular}
                """);

        assertThat(types(blocks)).containsExactly("RawBlock");
    }

    @Test
    void 칸_안의_모르는_명령은_버리지_않고_raw로_남긴다() throws Exception {
        List<JsonNode> blocks = blocks("""
                \\begin{tabular}{|c|c|}
                \\hline \\square & \\text{가} \\\\
                \\hline
                \\end{tabular}
                """);

        assertThat(types(blocks)).containsExactly("Table");
        assertThat(blocks.get(0).toString()).contains("RawInline", "\\\\square", "\\\\text{가}");
    }

    private List<JsonNode> blocks(String markdown) throws Exception {
        return blocks(markdown, WorksheetRenderer.MANUSCRIPT_FORMAT);
    }

    private List<JsonNode> blocks(String input, String format) throws Exception {
        Path md = Files.writeString(dir.resolve("in.txt"), input);
        Path filter = LuaFilters.in(PandocTestSupport.worksheetDir().resolve("filters")).tables();
        String json = pandoc.run(List.of("-f", format, "--lua-filter=" + filter,
                "-t", "json", md.toString()), dir);
        List<JsonNode> out = new ArrayList<>();
        new ObjectMapper().readTree(json).path("blocks").forEach(out::add);
        return out;
    }

    private static List<String> types(List<JsonNode> blocks) {
        return blocks.stream().map(b -> b.path("t").asText()).toList();
    }
}
