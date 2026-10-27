package com.mathworksheet.pdf.convert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.mathworksheet.pdf.inspect.PdfInspector;

class PdfPageCacheTest {

    @TempDir
    Path dir;

    /** 부른 쪽을 기록하고 쪽마다 가짜 원문을 돌려주는 변환기 */
    static final class Recording implements PdfConverter {
        final List<String> calls = new ArrayList<>();

        @Override
        public Result convert(Path pdf, SortedSet<Integer> pages) {
            calls.add(PageSet.format(pages));
            Map<Integer, String> out = new LinkedHashMap<>();
            pages.forEach(p -> out.put(p, "{\"page\":" + p + ",\"lines\":[]}"));
            return new Result(out, "mmd", "{\"status\":\"completed\"}", pages.size());
        }
    }

    Path pdf() throws IOException {
        return Files.write(dir.resolve("a.pdf"), "%PDF-1.4 a".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void 이미_변환한_쪽은_다시_부르지_않고_없는_쪽만_변환한다() throws IOException {
        PdfPageCache cache = new PdfPageCache(dir.resolve("cache"));
        Recording mathpix = new Recording();
        Path pdf = pdf();

        cache.get(pdf, PageSet.parse("5-6"), 10, mathpix);
        PdfPageCache.Outcome second = cache.get(pdf, PageSet.parse("4-7"), 10, mathpix);

        assertThat(mathpix.calls).containsExactly("5-6", "4,7");
        assertThat(second.pages()).containsOnlyKeys(4, 5, 6, 7);
        assertThat(second.converted()).containsExactly(4, 7);
        assertThat(cache.cached(pdf)).containsExactly(4, 5, 6, 7);
    }

    @Test
    void 새로_변환할_쪽이_상한을_넘으면_부르지_않는다() throws IOException {
        Recording mathpix = new Recording();
        assertThatThrownBy(() -> new PdfPageCache(dir.resolve("cache")).get(pdf(), PageSet.parse("1-5"), 4, mathpix))
                .hasMessageContaining("상한 4쪽");
        assertThat(mathpix.calls).isEmpty();
    }

    @Test
    void 재생_모드에서는_저장되지_않은_쪽이_있으면_멈춘다() throws IOException {
        assertThatThrownBy(() -> new PdfPageCache(dir.resolve("cache")).get(pdf(), PageSet.parse("1"), 10, null))
                .hasMessageContaining("재생 모드");
    }

    @Test
    void 실험_도구가_남긴_옛_형식_캐시를_쪽_단위로_옮겨_쓴다() throws IOException {
        Path pdf = pdf();
        String key = PdfInspector.sha256(pdf).substring(0, 16);
        Path legacy = Files.createDirectories(dir.resolve("cache").resolve(key + "_p5_11"));
        Files.writeString(legacy.resolve("lines.json"), "{\"pages\":[{\"page\":5,\"lines\":[]},{\"page\":11,\"lines\":[]}]}");
        Recording mathpix = new Recording();

        PdfPageCache.Outcome r = new PdfPageCache(dir.resolve("cache")).get(pdf, PageSet.parse("5,11"), 0, mathpix);

        assertThat(mathpix.calls).isEmpty();
        assertThat(r.pages().get(11)).contains("\"page\":11");
    }
}
