package com.mathworksheet.problem.quality;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mathworksheet.config.AppPaths;
import com.mathworksheet.worksheet.LuaFilters;
import com.mathworksheet.worksheet.WorksheetRenderer;
import com.mathworksheet.worksheet.domain.ProblemSnapshot;
import com.mathworksheet.worksheet.domain.SpaceSize;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Item;
import com.mathworksheet.worksheet.manuscript.ManuscriptAssembler.Layout;
import com.mathworksheet.worksheet.pandoc.PandocException;
import com.mathworksheet.worksheet.pandoc.PandocRunner;

/**
 * 시험 변환(설계서 5장 5단계): 문제 하나짜리 원고를 Pandoc으로 Word로 바꿔 본다(0.2~0.5초).
 * "Could not convert TeX math" 경고가 나오면 그 수식은 Word 수식이 되지 않는다. 미리보기(KaTeX)로는 보이지만
 * Word에서 깨지는 LaTeX를 문제은행에 들어가기 전에 잡는다. 원고 조립은 문제지 생성과 같은 코드를 쓴다.
 */
@Component
public class TrialConverter {

    private static final Logger log = LoggerFactory.getLogger(TrialConverter.class);

    /** 경고 첫 줄: "[WARNING] Could not convert TeX math \frac{1}{2, rendering as TeX:" */
    private static final Pattern FAILED_MATH = Pattern.compile("Could not convert TeX math (.*), rendering as TeX");
    /** 그림 크기 계산에만 쓰인다. 변환 성공 여부와 상관없다 */
    private static final Layout LAYOUT = new Layout(type -> BigDecimal.ONE, new BigDecimal("8.2"));

    private final PandocRunner pandoc;
    private final Path workRoot;
    private final Path tablesFilter;
    private final ManuscriptAssembler assembler = new ManuscriptAssembler();
    private final ObjectMapper json = new ObjectMapper();

    /** @param filters 문제지 생성과 같은 표 변환 필터(LaTeX 표 → Word 표)를 거친다 */
    public TrialConverter(PandocRunner pandoc, AppPaths paths, LuaFilters filters) {
        this.pandoc = pandoc;
        this.workRoot = paths.work();
        this.tablesFilter = filters.tables();
    }

    /**
     * @param failedMath Word로 바뀌지 않는 수식·표. 수식은 Pandoc 경고에서, 표 등 LaTeX 덩어리는 표 변환 필터를 거친 뒤에도
     *                   남은 것(Pandoc이 경고 없이 버림)에서 모은다. 검수 화면에서 빨갛게 표시한다
     */
    public record Result(List<String> failedMath) {

        public boolean ok() {
            return failedMath.isEmpty();
        }
    }

    /** @throws PandocException 두 번 실행해도 Pandoc이 실패함(설계서 5장: 자동 재시도 1회 후 로그) */
    public Result convert(ProblemSnapshot snapshot) {
        String markdown = assembler.assemble(List.of(new Item(snapshot, SpaceSize.NORMAL)), LAYOUT).markdown();
        Path dir = workRoot.resolve("trial-" + UUID.randomUUID());
        try {
            Files.createDirectories(dir);
            Path in = Files.writeString(dir.resolve("problem.md"), markdown);
            List<String> reading = List.of("-f", WorksheetRenderer.MANUSCRIPT_FORMAT,
                    "--lua-filter=" + tablesFilter.toAbsolutePath());
            List<String> toDocx = new ArrayList<>(reading);
            toDocx.addAll(List.of("-t", "docx", "-o", dir.resolve("problem.docx").toString(), in.toString()));
            List<String> toJson = new ArrayList<>(reading);
            toJson.addAll(List.of("-t", "json", in.toString()));

            List<String> failed = new ArrayList<>(failedMath(run(toDocx, dir).stderr()));
            for (String latex : leftoverLatex(run(toJson, dir).stdout())) {
                if (!failed.contains(latex)) {
                    failed.add(latex);
                }
            }
            return new Result(failed);
        } catch (IOException e) {
            throw new UncheckedIOException("시험 변환 준비 실패", e);
        } finally {
            deleteTree(dir);
        }
    }

    private PandocRunner.Output run(List<String> args, Path dir) {
        try {
            return pandoc.execute(args, dir);
        } catch (PandocException first) {
            log.warn("시험 변환 실패, 한 번 더 시도: {}", first.getMessage());
            return pandoc.execute(args, dir);
        }
    }

    /** 필터를 거친 뒤에도 남은 LaTeX 덩어리(RawBlock·RawInline, 형식 tex/latex). Word에서 경고 없이 사라진다 */
    List<String> leftoverLatex(String astJson) throws IOException {
        List<String> found = new ArrayList<>();
        collect(json.readTree(astJson).path("blocks"), found);
        return found;
    }

    private static void collect(JsonNode node, List<String> found) {
        if (node.isObject()) {
            String t = node.path("t").asText("");
            JsonNode c = node.get("c");
            if (("RawBlock".equals(t) || "RawInline".equals(t)) && c != null && c.size() == 2) {
                String format = c.get(0).asText();
                if ("tex".equals(format) || "latex".equals(format)) {
                    found.add(c.get(1).asText().strip());
                }
                return;
            }
            node.forEach(child -> collect(child, found));
        } else if (node.isArray()) {
            node.forEach(child -> collect(child, found));
        }
    }

    static List<String> failedMath(String stderr) {
        List<String> found = new ArrayList<>();
        Matcher m = FAILED_MATH.matcher(stderr == null ? "" : stderr);
        while (m.find()) {
            if (!found.contains(m.group(1))) {
                found.add(m.group(1));
            }
        }
        return found;
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            log.debug("시험 변환 임시 폴더를 지우지 못했습니다: {}", dir);
        }
    }
}
