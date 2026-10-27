package com.mathworksheet.ai.cli;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mathworksheet.ai.CachedLlmClient;
import com.mathworksheet.ai.ClaudeLlmClient;
import com.mathworksheet.ai.LlmCredentialsProvider;
import com.mathworksheet.ai.eval.AiEval;
import com.mathworksheet.ai.eval.AiReport;
import com.mathworksheet.ai.eval.EvalProblem;
import com.mathworksheet.ai.task.AiTasks;

/**
 * 2단계 AI 품질 측정 콘솔 도구. {@code ./gradlew aiTool --args="eval …"}
 * <pre>
 * key                                   LLM 키가 있는지(가린 끝 4자리만)
 * eval --sets-file 파일                 줄마다 "결과폴더=중단원[+중단원]"(UTF-8). --sets 폴더=중단원,… 도 됨
 *      [--results ../output/pdf-eval/dev-full] [--labels ../samples/labels-pdf] [--out 폴더]
 *      [--classify 60] [--variants 30] [--limit 0] [--max-calls 600] [--max-dollars 10] [--replay]
 * </pre>
 * 같은 요청은 저장본(--cache, 기본 ../output/ai-eval/cache)을 쓴다. --replay면 새로 부르지 않는다.
 */
public final class AiCli {

    private AiCli() {
    }

    public static void main(String[] args) {
        if (args.length == 0) {
            System.out.println("명령: key | eval");
            System.exit(2);
        }
        Map<String, String> o = options(Arrays.copyOfRange(args, 1, args.length));
        int code;
        try {
            code = switch (args[0]) {
                case "key" -> key(o);
                case "eval" -> eval(o);
                default -> {
                    System.out.println("모르는 명령: " + args[0]);
                    yield 2;
                }
            };
        } catch (RuntimeException e) {
            System.out.println("오류: " + e.getMessage());
            code = 2;
        }
        // 스킬 스크립트(java_tool)가 이 줄로 종료 코드를 읽는다
        System.out.println("exit=" + code);
        System.exit(code);
    }

    static LlmCredentialsProvider provider(Map<String, String> o) {
        String appData = System.getenv().getOrDefault("APPDATA", System.getProperty("user.home"));
        return LlmCredentialsProvider.forCli(Path.of(appData, "MathWorksheet", "config", "settings.json"),
                Path.of(o.getOrDefault("local-config", "application-local.yml")));
    }

    static int key(Map<String, String> o) {
        var k = provider(o).get();
        System.out.println(k.map(s -> "LLM 키 있음: " + LlmCredentialsProvider.mask(s)).orElse("LLM 키 없음"));
        return k.isPresent() ? 0 : 1;
    }

    static int eval(Map<String, String> o) {
        String runId = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path results = Path.of(o.getOrDefault("results", "../output/pdf-eval/dev-full"));
        Path out = Path.of(o.getOrDefault("out", "../output/ai-eval/" + runId));
        List<AiEval.SetSpec> sets = new ArrayList<>();
        // 한글 단원 이름은 파일로 받는다(Windows에서 gradle --args의 한글이 깨짐)
        List<String> specs;
        try {
            specs = o.containsKey("sets-file") ? Files.readAllLines(Path.of(o.get("sets-file")), java.nio.charset.StandardCharsets.UTF_8)
                    : List.of(require(o, "sets").split(","));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        for (String s : specs) {
            if (s.isBlank() || s.startsWith("#")) {
                continue;
            }
            String[] kv = s.split("=", 2);
            sets.add(new AiEval.SetSpec(kv[0].strip(), results.resolve(kv[0].strip()), List.of(kv[1].strip().split("\\+"))));
        }
        boolean replay = o.containsKey("replay");
        var budget = new CachedLlmClient.Budget(Integer.parseInt(o.getOrDefault("max-calls", "600")),
                Double.parseDouble(o.getOrDefault("max-dollars", "10")));
        LlmCredentialsProvider provider = provider(o);
        if (!replay) {
            System.out.println(provider.get().map(k -> "LLM 키: " + LlmCredentialsProvider.mask(k)).orElse("LLM 키 없음(저장본만 쓸 수 있음)"));
        }
        var llm = new CachedLlmClient(replay ? null : ClaudeLlmClient.create(provider),
                Path.of(o.getOrDefault("cache", "../output/ai-eval/cache")), budget);
        var options = new AiEval.Options(Integer.parseInt(o.getOrDefault("classify", "60")),
                Integer.parseInt(o.getOrDefault("variants", "30")), Integer.parseInt(o.getOrDefault("limit", "0")));
        System.out.printf("상한: 호출 %d회, $%.2f%s%n", Integer.parseInt(o.getOrDefault("max-calls", "600")),
                Double.parseDouble(o.getOrDefault("max-dollars", "10")), options.limit() > 0 ? ", 작업마다 " + options.limit() + "문제" : "");
        AiEval.Run run = AiEval.run(sets, new AiTasks(llm), options);
        List<EvalProblem> all = sets.stream().flatMap(s -> AiEval.load(s).stream()).toList();
        Map<String, String> labels = AiReport.labelAnswers(Path.of(o.getOrDefault("labels", "../samples/labels-pdf")),
                sets.stream().map(AiEval.SetSpec::name).toList());
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("runId", runId);
        raw.put("models", AiTasks.models());
        raw.put("calls", budget.calls());
        raw.put("cachedHits", budget.cachedHits());
        raw.put("dollars", budget.dollars());
        raw.put("stoppedBy", run.stoppedBy());
        raw.put("types", run.types());
        raw.put("items", run.items());
        AiEval.write(out.resolve("results.json"), raw);
        write(out.resolve("summary.md"), AiReport.summary(run, all, labels, budget, runId));
        write(out.resolve("review-types.md"), AiReport.reviewTypes(run, all));
        write(out.resolve("review-variants.md"), AiReport.reviewVariants(run));
        System.out.printf("새 호출 %d회, 저장본 %d회, 비용 $%.3f%s%n결과: %s%n", budget.calls(), budget.cachedHits(), budget.dollars(),
                run.stoppedBy() == null ? "" : " (멈춤: " + run.stoppedBy() + ")", out.resolve("summary.md"));
        return run.stoppedBy() == null ? 0 : 1;
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    static Map<String, String> options(String[] args) {
        Map<String, String> o = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (args[i].startsWith("--")) {
                String k = args[i].substring(2);
                if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                    o.put(k, args[++i]);
                } else {
                    o.put(k, "true");
                }
            }
        }
        return o;
    }

    private static String require(Map<String, String> o, String k) {
        String v = o.get(k);
        if (v == null) {
            throw new IllegalArgumentException("--" + k + " 가 필요합니다");
        }
        return v;
    }
}
