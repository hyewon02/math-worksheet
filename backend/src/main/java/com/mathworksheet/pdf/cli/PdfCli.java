package com.mathworksheet.pdf.cli;

import java.io.IOException;
import java.net.http.HttpClient;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.mathworksheet.ocr.MathpixCredentialsProvider;
import com.mathworksheet.ocr.OcrException;
import com.mathworksheet.pdf.PageInputs;
import com.mathworksheet.pdf.answer.AnswerEntry;
import com.mathworksheet.pdf.answer.AnswerEval;
import com.mathworksheet.pdf.answer.AnswerKeyParser;
import com.mathworksheet.pdf.answer.AnswerMatcher;
import com.mathworksheet.pdf.answer.AnswerReport;
import com.mathworksheet.pdf.convert.MathpixPdfConverter;
import com.mathworksheet.pdf.figure.FigureRenderer;
import com.mathworksheet.pdf.convert.PageSet;
import com.mathworksheet.pdf.convert.PdfConverter;
import com.mathworksheet.pdf.convert.PdfPageCache;
import com.mathworksheet.pdf.inspect.PdfInspector;
import com.mathworksheet.pdf.inspect.TextLayerReader;
import com.mathworksheet.pdf.layout.MathpixFooter;
import com.mathworksheet.pdf.layout.MathpixPage;
import com.mathworksheet.pdf.split.BodyIntegrity;
import com.mathworksheet.pdf.split.PdfProblemSplitter;
import com.mathworksheet.pdf.split.SectionRules;
import com.mathworksheet.pdf.split.SplitEval;
import com.mathworksheet.pdf.split.SplitReport;
import com.mathworksheet.pdf.inspect.PdfInspector.Inspection;
import com.mathworksheet.pdf.inspect.PdfInspector.PageInfo;

/**
 * v2 1단계(PDF 변환·분리 검증)용 개발 도구. 스킬 스크립트가 부른다(설계서 16장).
 * <pre>
 * inspect --pdf 파일|폴더 --out 폴더        무료 조사: 쪽 수, 책갈피, 쪽 레이블, 글자 층 품질, 인쇄 쪽 번호
 * convert --pdf 파일 --pages 5,11-12 --max N [--replay]
 *                                          Mathpix PDF 변환. 캐시에 없는 쪽만, 새로 변환하는 쪽이 N 이하일 때만 부른다
 * split   --pdf 파일 --pages 5-50|cached --out 폴더 [--rules 구역설정.json] [--labels 라벨.json]
 *                                          저장된 변환 결과로 문제 나누기(Mathpix를 부르지 않는다)
 * figures --pdf 파일 --pages 쪽 --out 폴더 [--rules 구역설정.json]
 *                                          나눈 문제의 그림을 600dpi 회색조로 렌더링하고 인쇄 확인용 figures.md
 * answers --pdf 문제파일 --pages 쪽 --answer-pdf 정답파일 --answer-pages 쪽 --out 폴더 [--rules 구역설정.json] [--labels 라벨.json]
 *                                          나눈 문제와 정답지 답을 구역 + 쪽 범위 + 번호로 짝짓고 최종 답을 뽑는다
 * </pre>
 * 변환 원문은 "파일 해시 + 쪽" 단위로 {@code output/pdf-eval/cache/}에 두고 다시 쓴다. 키는 ••••1234로만 보인다.
 * 마지막 줄에 exit=N(0 정상, 1 검사 불일치, 2 오류).
 */
public final class PdfCli {

    static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private PdfCli() {
    }

    public static void main(String[] args) {
        // 수식 글꼴은 유니코드 대응이 없다는 경고가 쪽마다 수십 줄 나온다(알려진 일, 설계서 4장). 콘솔에서는 끈다
        ((ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger("org.apache.pdfbox"))
                .setLevel(ch.qos.logback.classic.Level.ERROR);
        ((ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger("org.apache.fontbox"))
                .setLevel(ch.qos.logback.classic.Level.ERROR);
        int code;
        try {
            code = run(args);
        } catch (OcrException e) {
            System.out.println("Mathpix 실패: " + e.getMessage() + (e.isRetryable() ? " (다시 시도 가능)" : ""));
            code = 2;
        } catch (RuntimeException e) {
            System.out.println("오류: " + e.getMessage());
            code = 2;
        }
        System.out.println("exit=" + code);
        System.exit(code);
    }

    static int run(String[] args) {
        if (args.length == 0) {
            System.out.println("명령: inspect | convert | split | answers | figures");
            return 2;
        }
        Map<String, String> o = parse(args);
        return switch (args[0]) {
            case "inspect" -> inspect(o);
            case "convert" -> convert(o);
            case "split" -> split(o);
            case "display" -> display(o);
            case "textcheck" -> textCheck(o);
            case "answers" -> answers(o);
            case "figures" -> figures(o);
            case "text" -> text(o);
            case "pages" -> renderPages(o);
            default -> {
                System.out.println("알 수 없는 명령: " + args[0]);
                yield 2;
            }
        };
    }

    static int inspect(Map<String, String> o) {
        Path out = Path.of(require(o, "out"));
        List<Path> pdfs = pdfs(Path.of(require(o, "pdf")));
        StringBuilder md = new StringBuilder("# PDF 조사(무료)\n\n");
        List<Inspection> all = new ArrayList<>();
        for (Path pdf : pdfs) {
            Inspection r = PdfInspector.inspect(pdf);
            all.add(r);
            long printed = r.pages().stream().filter(p -> p.printed() != null).count();
            System.out.printf("%s: %d쪽, 책갈피 %d, 쪽 레이블 %s, 글자 층 %s(한글 %.0f%%), 인쇄 쪽 번호 %d/%d%n",
                    pdf.getFileName(), r.pageCount(), r.outline().size(), r.labelsUsable() ? "있음" : "없음/기본값",
                    r.textLayer(), r.hangulRatio() * 100, printed, r.pageCount());
            md.append("## ").append(pdf.getFileName()).append("\n\n")
                    .append(String.format("- %d쪽, CropBox %.0f×%.0fpt, 책갈피 %d개, 쪽 레이블 %s, 글자 층 %s(한글 %.0f%%)%n%n",
                            r.pageCount(), r.cropWidth(), r.cropHeight(), r.outline().size(),
                            r.labelsUsable() ? "실제 쪽 번호" : "없음/기본값", r.textLayer(), r.hangulRatio() * 100))
                    .append("| 쪽 | 레이블 | 인쇄 쪽 | 출처 | 꼬리말 | 한글 | 첫 줄 |\n| --- | --- | --- | --- | --- | --- | --- |\n");
            for (PageInfo p : r.pages()) {
                md.append(String.format("| %d | %s | %s | %s | %s | %.0f%% | %s |%n", p.page(), nz(p.label()), nz(p.printed()),
                        nz(p.printedSource()), nz(p.footer()), p.hangulRatio() * 100, p.firstLine().replace("|", "/")));
            }
            md.append('\n');
        }
        write(out.resolve("inspect.json"), json(all));
        write(out.resolve("inspect.md"), md.toString());
        System.out.println("결과: " + out.resolve("inspect.md"));
        return 0;
    }

    static int convert(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        SortedSet<Integer> pages = PageSet.parse(require(o, "pages"));
        boolean replay = o.containsKey("replay");
        int max = replay ? 0 : Integer.parseInt(require(o, "max"));
        PdfConverter converter = null;
        if (!replay) {
            var provider = provider(o);
            var key = provider.get().orElseThrow(() -> new IllegalStateException("Mathpix 키가 없습니다. application-local.yml을 확인해 주세요"));
            System.out.println("키: " + key.maskedKey());
            converter = new MathpixPdfConverter(provider::get,
                    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(),
                    MathpixPdfConverter.BASE, Duration.ofSeconds(3),
                    Duration.ofMinutes(20), d -> Thread.sleep(d.toMillis()));
        }
        var cache = new PdfPageCache(cacheDir(o));
        var before = cache.cached(pdf);
        var r = cache.get(pdf, pages, max, converter);
        System.out.printf("%s: 요청 %d쪽, 저장본 %d쪽, 새로 변환 %d쪽(%s)%n", pdf.getFileName(), pages.size(),
                pages.stream().filter(before::contains).count(), r.converted().size(),
                r.converted().isEmpty() ? "호출 없음" : PageSet.format(r.converted()));
        return 0;
    }

    /** 무료 글자 대조 측정: 글자 층과 다른 줄을 적는다(Mathpix 호출 없음) */
    static int textCheck(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        PageInputs.Loaded loaded = load(pdf, PageSet.parse(require(o, "pages")), o);
        PdfProblemSplitter.Result r = new PdfProblemSplitter(SectionRules.defaults()).split(loaded.inputs());
        StringBuilder md = new StringBuilder();
        int flagged = 0;
        int[] counts = new int[2];
        for (var p : r.problems()) {
            var pages = loaded.inputs().stream().filter(i -> p.pages().contains(i.mathpix().page())).toList();
            var diffs = com.mathworksheet.problem.quality.TextLayerCheck.check(p.body(), pages, counts);
            flagged += diffs.isEmpty() ? 0 : 1;
            for (var d : diffs) {
                md.append(d.missing()).append('\t').append(d.page()).append("쪽 ").append(p.label()).append('\t')
                        .append(d.mathpix().replace("\n", " ")).append("\t=> ").append(d.layer()).append('\n');
            }
        }
        write(Path.of(require(o, "out")).resolve("textcheck.tsv"), md.toString());
        System.out.printf("%s: 문제 %d개 중 다른 줄 있음 %d개, 비교한 줄 %d, 글자 층 없어 건너뜀 %d%n", pdf.getFileName(), r.problems().size(), flagged, counts[0], counts[1]);
        return 0;
    }

    /** 표시 보정 측정: 문제마다 □ 넣을 자리와 뺄 공백을 앞뒤 글자와 함께 적는다(Mathpix 호출 없음) */
    static int display(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        PageInputs.Loaded loaded = load(pdf, PageSet.parse(require(o, "pages")), o);
        PdfProblemSplitter.Result r = new PdfProblemSplitter(SectionRules.defaults()).split(loaded.inputs());
        int spaces = 0;
        int boxes = 0;
        int touched = 0;
        StringBuilder md = new StringBuilder();
        for (var p : r.problems()) {
            var pages = loaded.inputs().stream().filter(i -> p.pages().contains(i.mathpix().page())).toList();
            var edits = com.mathworksheet.problem.quality.DisplayEdits.compute(p.body(), pages);
            touched += edits.isEmpty() ? 0 : 1;
            for (var e : edits) {
                String near = p.body().substring(Math.max(0, e.at() - 8), e.at()) + "|" + (e.delete() > 0 ? "" : e.insert() + "|")
                        + p.body().substring(Math.min(p.body().length(), e.at() + e.delete()), Math.min(p.body().length(), e.at() + e.delete() + 8));
                spaces += e.delete();
                boxes += e.delete() == 0 ? 1 : 0;
                md.append(e.delete() > 0 ? "공백 " : "빈칸 ").append(p.page()).append("쪽 ").append(p.label()).append(": ")
                        .append(near.replace("\n", "⏎")).append('\n');
            }
        }
        write(Path.of(require(o, "out")).resolve("display.md"), md.toString());
        System.out.printf("%s: 문제 %d개 중 보정 %d개, 공백 %d, 빈칸 %d%n", pdf.getFileName(), r.problems().size(), touched, spaces, boxes);
        return 0;
    }

    static int split(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        Path out = Path.of(require(o, "out"));
        // "cached": 저장본이 있는 쪽 전부(본문 불변 검사용, 변환 호출 없음)
        SortedSet<Integer> pages = "cached".equals(require(o, "pages")) ? new PdfPageCache(cacheDir(o)).cached(pdf)
                : PageSet.parse(require(o, "pages"));
        SectionRules rules = o.containsKey("rules") ? SectionRules.load(Path.of(o.get("rules"))) : SectionRules.defaults();
        PageInputs.Loaded loaded = load(pdf, pages, o);
        PdfProblemSplitter.Result r = new PdfProblemSplitter(rules).split(loaded.inputs());
        Map<Integer, MathpixPage> byPage = new LinkedHashMap<>();
        loaded.inputs().forEach(i -> byPage.put(i.mathpix().page(), i.mathpix()));
        List<String> changed = BodyIntegrity.check(r.problems(), byPage);
        write(out.resolve("integrity.json"), json(Map.of("problems", r.problems().size(), "changed", changed)));
        System.out.printf("본문 원문 대조: 문제 %d개, 불일치 %d%n", r.problems().size(), changed.size());
        changed.forEach(c -> System.out.println("  불일치 " + c));
        write(out.resolve("split.json"), json(r));
        write(out.resolve("split.md"), SplitReport.markdown(pdf.getFileName().toString(), r));
        long flagged = r.problems().stream().filter(p -> !p.issues().isEmpty()).count();
        System.out.printf("%s: %d쪽에서 문제 %d개(확인 필요 %d), 구역 %d개%n", pdf.getFileName(), pages.size(),
                r.problems().size(), flagged, r.sections().size());
        System.out.println("결과: " + out.resolve("split.md"));
        if (o.containsKey("labels")) {
            SplitEval.Report rep = SplitEval.load(Path.of(o.get("labels"))).compare(r.problems());
            write(out.resolve("split-eval.json"), json(rep));
            write(out.resolve("split-eval.md"), evalMarkdown(rep));
            System.out.printf("정확도: 찾음 %d/%d(%.1f%%), 본문 첫머리까지 맞음 %d(%.1f%%), 없는 문제 %d, 남는 문제 %d%s%n", rep.found(),
                    rep.labels(), rep.recall() * 100, rep.exact(), rep.exactRate() * 100, rep.missing().size(),
                    rep.extra().size(), rep.checked() ? "" : " [라벨: 사람 확인 안 함]");
            return rep.found() == rep.labels() && rep.extra().isEmpty() && rep.startMismatch() == 0 && changed.isEmpty() ? 0 : 1;
        }
        return changed.isEmpty() ? 0 : 1;
    }

    static String evalMarkdown(SplitEval.Report r) {
        StringBuilder md = new StringBuilder("# 문제 나누기 정확도: ").append(r.file()).append("\n\n");
        md.append(String.format("- 라벨 %d개%s%n- 찾음 %d(%.1f%%), 본문 첫머리까지 맞음 %d(%.1f%%)%n- 없는 문제 %d, 남는 문제 %d, 첫머리 다름 %d%n%n",
                r.labels(), r.checked() ? "(사람 확인함)" : "(사람 확인 안 함)", r.found(), r.recall() * 100, r.exact(),
                r.exactRate() * 100, r.missing().size(), r.extra().size(), r.startMismatch()));
        md.append("## 없는 문제\n\n");
        r.missing().forEach(m -> md.append("- ").append(m).append("\n"));
        md.append("\n## 남는 문제\n\n");
        r.extra().forEach(m -> md.append("- ").append(m).append("\n"));
        md.append("\n## 첫머리 다름\n\n");
        r.mismatches().forEach(m -> md.append("- ").append(m).append("\n"));
        return md.toString();
    }

    static int answers(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        Path answerPdf = Path.of(require(o, "answer-pdf"));
        Path out = Path.of(require(o, "out"));
        SectionRules rules = o.containsKey("rules") ? SectionRules.load(Path.of(o.get("rules"))) : SectionRules.defaults();
        PdfProblemSplitter.Result split = new PdfProblemSplitter(rules)
                .split(load(pdf, PageSet.parse(require(o, "pages")), o).inputs());
        List<AnswerKeyParser.PageInput> answerPages = load(answerPdf, PageSet.parse(require(o, "answer-pages")), o).inputs()
                .stream().map(i -> new AnswerKeyParser.PageInput(i.mathpix(), i.text())).toList();
        List<AnswerEntry> entries = AnswerKeyParser.parse(answerPages);
        List<AnswerMatcher.Match> matches = AnswerMatcher.match(split.problems(), entries);
        write(out.resolve("answers.json"), json(Map.of("entries", entries, "matches", matches)));
        write(out.resolve("answers.md"), AnswerReport.markdown(pdf.getFileName().toString(), entries, matches));
        long found = matches.stream().filter(AnswerMatcher.Match::found).count();
        long extracted = matches.stream().filter(m -> m.finalAnswer().answer() != null).count();
        System.out.printf("%s: 문제 %d개, 정답 찾음 %d, 최종 답 규칙으로 뽑음 %d, 정답지 답 %d개%n", pdf.getFileName(),
                matches.size(), found, extracted, entries.size());
        System.out.println("결과: " + out.resolve("answers.md"));
        if (o.containsKey("labels")) {
            AnswerEval.Report rep = AnswerEval.compare(SplitEval.load(Path.of(o.get("labels"))), matches);
            write(out.resolve("answer-eval.json"), json(rep));
            StringBuilder md = new StringBuilder("# 정답 정확도: ").append(rep.file()).append("\n\n")
                    .append(String.format("- 정답이 적힌 라벨 %d개%s%n- 정답지 답 찾음 %d, 최종 답 뽑음 %d, 맞음 %d, **틀림 %d**%n%n",
                            rep.withAnswer(), rep.checked() ? "(사람 확인함)" : "(사람 확인 안 함)", rep.found(), rep.extracted(),
                            rep.correct(), rep.wrong()))
                    .append("## 틀림\n\n");
            rep.wrongCases().forEach(w -> md.append("- ").append(w).append("\n"));
            md.append("\n## 정답지 답 못 찾음\n\n");
            rep.notFound().forEach(w -> md.append("- ").append(w).append("\n"));
            write(out.resolve("answer-eval.md"), md.toString());
            System.out.printf("정답 정확도: 찾음 %d/%d, 뽑음 %d, 맞음 %d, 틀림 %d%s%n", rep.found(), rep.withAnswer(), rep.extracted(),
                    rep.correct(), rep.wrong(), rep.checked() ? "" : " [라벨: 사람 확인 안 함]");
            return rep.wrong() == 0 && rep.found() == rep.withAnswer() ? 0 : 1;
        }
        return 0;
    }

    /** 개발 확인용: PDFBox 글자 층을 쪽별로(위치 포함) 파일에 쓴다. 라벨을 만들 때 분리기와 다른 근거로 쓴다 */
    static int text(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        Path out = Path.of(require(o, "out"));
        StringBuilder sb = new StringBuilder();
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf.toFile())) {
            for (int p : PageSet.parse(require(o, "pages"))) {
                var t = TextLayerReader.read(doc, p);
                sb.append("=== ").append(p).append("쪽\n");
                for (var l : t.lines()) {
                    sb.append(String.format("[%3.0f,%3.0f] %s%n", l.x(), l.y(), l.text()));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        write(out, sb.toString());
        System.out.println("결과: " + out);
        return 0;
    }

    /** 개발 확인용: 쪽 전체를 그림으로(라벨을 사람 눈으로 만들 때). 기본 90dpi */
    static int renderPages(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        Path out = Path.of(require(o, "out"));
        float dpi = Float.parseFloat(o.getOrDefault("dpi", "90"));
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf.toFile())) {
            var renderer = new org.apache.pdfbox.rendering.PDFRenderer(doc);
            Files.createDirectories(out);
            for (int p : PageSet.parse(require(o, "pages"))) {
                var img = renderer.renderImageWithDPI(p - 1, dpi, org.apache.pdfbox.rendering.ImageType.RGB);
                javax.imageio.ImageIO.write(img, "png", out.resolve(String.format("p%02d.png", p)).toFile());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        System.out.println("결과: " + out);
        return 0;
    }

    static int figures(Map<String, String> o) {
        Path pdf = Path.of(require(o, "pdf"));
        Path out = Path.of(require(o, "out"));
        SectionRules rules = o.containsKey("rules") ? SectionRules.load(Path.of(o.get("rules"))) : SectionRules.defaults();
        PageInputs.Loaded loaded = load(pdf, PageSet.parse(require(o, "pages")), o);
        PdfProblemSplitter.Result split = new PdfProblemSplitter(rules).split(loaded.inputs());
        Map<Integer, MathpixPage> pages = new LinkedHashMap<>();
        loaded.inputs().forEach(i -> pages.put(i.mathpix().page(), i.mathpix()));
        List<FigureRenderer.Rendered> rendered = FigureRenderer.render(pdf, split.problems(), pages, out.resolve("png"));
        StringBuilder md = new StringBuilder("# 그림 인쇄 확인: ").append(pdf.getFileName()).append("\n\n")
                .append("600dpi, 회색조, 책에 인쇄된 크기 그대로입니다.\n\n");
        int kept = 0;
        int colorful = 0;
        for (FigureRenderer.Rendered r : rendered) {
            if (r.file() == null) {
                md.append("- ").append(r.marker()).append(": ").append(r.skipped()).append("\n\n");
                continue;
            }
            kept++;
            colorful += r.colorful() ? 1 : 0;
            md.append(String.format("**%s** (%.2f×%.2fcm%s)%n%n![](png/%s){width=%.2fcm}%n%n", r.marker(), r.widthCm(),
                    r.heightCm(), r.colorful() ? ", 색 그림: 흑백 인쇄 확인" : "", r.file().getFileName(), r.widthCm()));
        }
        write(out.resolve("figures.md"), md.toString());
        write(out.resolve("figures.json"), json(rendered));
        System.out.printf("%s: 그림 %d개(저장 %d, 뺌 %d, 색 그림 %d)%n", pdf.getFileName(), rendered.size(), kept,
                rendered.size() - kept, colorful);
        System.out.println("결과: " + out.resolve("figures.md"));
        return 0;
    }

    /** 저장된 Mathpix 원문 + 글자 층 + 인쇄 쪽 번호(앱과 같은 {@link PageInputs}) */
    static PageInputs.Loaded load(Path pdf, SortedSet<Integer> pages, Map<String, String> o) {
        PdfPageCache cache = new PdfPageCache(cacheDir(o));
        return PageInputs.build(pdf, cache.get(pdf, pages, 0, null).pages());
    }

    static MathpixCredentialsProvider provider(Map<String, String> o) {
        String appData = System.getenv().getOrDefault("APPDATA", System.getProperty("user.home"));
        return MathpixCredentialsProvider.forCli(
                Path.of(appData, "MathWorksheet", "config", "settings.json"),
                Path.of(o.getOrDefault("local-config", "application-local.yml")));
    }

    static Path cacheDir(Map<String, String> o) {
        return Path.of(o.getOrDefault("cache", "../output/pdf-eval/cache"));
    }

    // ---------- 공용 ----------

    static List<Path> pdfs(Path path) {
        if (!Files.isDirectory(path)) {
            return List.of(path);
        }
        try (Stream<Path> walk = Files.walk(path)) {
            return walk.filter(p -> p.toString().toLowerCase().endsWith(".pdf")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String nz(Object o) {
        return o == null ? "" : o.toString();
    }

    static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static void write(Path file, String content) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, content, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String require(Map<String, String> o, String key) {
        String v = o.get(key);
        if (v == null || v.isBlank()) {
            throw new IllegalArgumentException("--" + key + " 이(가) 필요합니다");
        }
        return v;
    }

    static Map<String, String> parse(String[] args) {
        Map<String, String> o = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].startsWith("--")) {
                String key = args[i].substring(2);
                String value = i + 1 < args.length && !args[i + 1].startsWith("--") ? args[++i] : "true";
                o.put(key, value);
            }
        }
        return o;
    }
}
