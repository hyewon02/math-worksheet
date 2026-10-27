package com.mathworksheet.split;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.mathworksheet.problem.structure.ProblemStructurer;
import com.mathworksheet.problem.structure.ProblemStructurer.Structured;
import com.mathworksheet.split.OcrPage.Line;
import com.mathworksheet.split.ProblemSplitter.Segment;

/**
 * 개발 PC 전용: 1단계에서 저장한 실제 Mathpix 원문(output/ocr-eval/cache, git 제외)으로 본문 불변을 확인한다.
 * 원문이 없으면(CI) 건너뛴다. 실제 문제집 글자라 저장소에 픽스처로 넣지 않는다.
 * v2 정리(2026-10-27)로 사진 영역 추천(RegionProposer·BodyCutter)을 지워, 번호 경계(ProblemSplitter)로 나눈 구간을 쓴다.
 * 1단계에서 PDF 변환 원문으로 바꾼다.
 */
class CachedSampleSweepTest {

    static final Path CACHE = Path.of("../output/ocr-eval/cache");

    @Test
    void 저장된_원문_9장에서_번호로_나눈_구간을_구조화해도_원문_글자를_바꾸지_않는다() throws IOException {
        assumeTrue(Files.isDirectory(CACHE), "저장된 원문 없음");
        List<Path> files;
        try (Stream<Path> list = Files.list(CACHE)) {
            files = list.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        assumeTrue(!files.isEmpty());
        StringBuilder report = new StringBuilder();
        for (Path f : files) {
            OcrPage page = OcrPage.parse(Files.readString(f, StandardCharsets.UTF_8));
            assertThat(page.consistent()).as("줄 글자 = 원문 text: %s", f.getFileName()).isTrue();

            report.append(f.getFileName().toString(), 0, 8).append(": ");
            List<String> numbers = new ArrayList<>();
            for (Segment seg : new ProblemSplitter().split(page.json()).segments()) {
                String body = page.lines().stream()
                        .filter(l -> l.index() >= seg.firstLine() && l.index() <= seg.lastLine() && l.isContent())
                        .map(Line::text).reduce("", String::concat);
                numbers.add(seg.kind() + ":" + seg.label());
                // 구조화는 글자를 바꾸지 않는다: 본문 + 보기 + 떼어낸 기호 = 원래 글자(순서 무시, 공백 제외)
                Structured s = ProblemStructurer.structure(body);
                String rebuilt = s.body().replace("::: bogi", "").replace(":::", "") + String.join("", s.choices())
                        + String.join("", s.separators());
                assertThat(sorted(nonSpace(rebuilt))).as("%s %s", f.getFileName(), seg.label())
                        .isEqualTo(sorted(nonSpace(body)));
                if (s.style() != ProblemStructurer.ChoiceStyle.NONE || s.bogi()) {
                    numbers.add("  └ 보기 " + s.choices().size() + "개(" + s.style() + ")" + (s.bogi() ? " <보기>" : ""));
                }
            }
            report.append(String.join(" ", numbers)).append(" | 못 읽은 곳 ").append(page.unreadBoxes().size()).append('\n');
        }
        System.out.println(report);
    }

    static String nonSpace(String s) {
        return s.replaceAll("\\s", "");
    }

    static String sorted(String s) {
        return s.codePoints().sorted().collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }
}
