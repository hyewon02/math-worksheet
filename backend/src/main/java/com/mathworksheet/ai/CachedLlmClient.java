package com.mathworksheet.ai;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 같은 요청(모델·지시·입력·스키마·온도)은 저장본을 쓰고, 새 호출은 실행 상한(호출 수·달러) 안에서만 한다.
 * inner가 null이면 재생 전용이다(저장본이 없으면 실패, 호출 없음).
 */
public class CachedLlmClient implements LlmClient {

    /** 실행 한 번의 상한과 누적 */
    public static final class Budget {
        final int maxCalls;
        final double maxDollars;
        int calls;
        int cachedHits;
        double dollars;

        public Budget(int maxCalls, double maxDollars) {
            this.maxCalls = maxCalls;
            this.maxDollars = maxDollars;
        }

        public int calls() {
            return calls;
        }

        public int cachedHits() {
            return cachedHits;
        }

        public double dollars() {
            return dollars;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final LlmClient inner;
    private final Path dir;
    private final Budget budget;

    public CachedLlmClient(LlmClient inner, Path dir, Budget budget) {
        this.inner = inner;
        this.dir = dir;
        this.budget = budget;
    }

    public Budget budget() {
        return budget;
    }

    static String key(Request r) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String s = String.join("\u0000", r.purpose().name(), r.model(), r.system(), r.user(), r.schemaName(),
                    r.schema().toString(), r.effort(), String.valueOf(r.maxTokens()));
            md.update(s.getBytes(StandardCharsets.UTF_8));
            // 그림이 있으면 그림 내용도 열쇠에 넣는다(그림이 없던 예전 저장본의 열쇠는 그대로)
            for (byte[] image : r.images()) {
                md.update((byte) 0);
                md.update(image);
            }
            return HexFormat.of().formatHex(md.digest()).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Response call(Request r) {
        Path file = dir.resolve(r.purpose().name().toLowerCase() + "-" + key(r) + ".json");
        try {
            if (Files.exists(file)) {
                JsonNode saved = JSON.readTree(file.toFile());
                synchronized (budget) {
                    budget.cachedHits++;
                }
                return new Response(saved.get("output"), saved.path("model").asText(), saved.path("inputTokens").asInt(),
                        saved.path("outputTokens").asInt(), saved.path("millis").asLong(), true);
            }
            if (inner == null) {
                throw new LlmException("저장된 답이 없습니다(재생 모드, " + r.purpose().label + ")");
            }
            // 여러 문제를 동시에 처리할 때도 상한을 넘지 않게: 호출 전에 자리를 잡아 두고, 끝나면 실제 비용을 더한다
            synchronized (budget) {
                if (budget.calls >= budget.maxCalls) {
                    throw new LlmBudgetException("이번 실행의 호출 상한(" + budget.maxCalls + "회)에 닿았습니다");
                }
                if (budget.dollars >= budget.maxDollars) {
                    throw new LlmBudgetException(String.format("이번 실행의 비용 상한($%.2f)에 닿았습니다", budget.maxDollars));
                }
                budget.calls++;
            }
            Response res = inner.call(r);
            synchronized (budget) {
                budget.dollars += res.cost();
            }
            Files.createDirectories(dir);
            ObjectNode o = JSON.createObjectNode();
            o.put("purpose", r.purpose().name());
            o.put("model", res.model());
            o.put("inputTokens", res.inputTokens());
            o.put("outputTokens", res.outputTokens());
            o.put("millis", res.millis());
            o.set("output", res.output());
            // 임시 파일에 쓰고 옮긴다: 다른 스레드가 반쯤 쓴 파일을 읽지 않게
            Path tmp = Files.createTempFile(dir, "llm", ".tmp");
            JSON.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), o);
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            return res;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
