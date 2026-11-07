package com.mathworksheet.ai.task;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mathworksheet.ai.JsonSchemaCheck;
import com.mathworksheet.ai.LlmClient;
import com.mathworksheet.ai.LlmClient.Purpose;
import com.mathworksheet.ai.LlmClient.Request;
import com.mathworksheet.ai.LlmClient.Response;
import com.mathworksheet.ai.LlmException;

/**
 * 허용 용도별 지시문과 답 형식(설계서 5장, CLAUDE.md 절대 원칙 2). LLM은 판단하거나 새로 쓰기만 하고,
 * 원본 본문·보기·정답지 정답을 바꾸지 않는다. 답은 스키마 검사를 통과해야 쓴다.
 * 지시문·모델을 바꾸면 결과가 달라지므로 ai-eval로 다시 잰다(에스컬레이션 대상).
 */
public final class AiTasks {

    /** 용도별 기본 모델(2026-10-27 사용자 승인: 분류·요약 Haiku, 인용·풀이 Sonnet, 변형 Opus) */
    public static final String HAIKU = "claude-haiku-5-5";
    public static final String SONNET = "claude-sonnet-5-5";
    public static final String OPUS = "claude-opus-5-5";

    static final String SYSTEM = """
            너는 한국 중학교 수학 학원에서 내신 시험지를 만드는 프로그램의 보조다.
            문제와 풀이는 출판사 교과서·정답지에서 자동으로 뽑은 원문이다. 원문은 고쳐 쓰지 않는다.
            그림은 볼 수 없고 본문에 [그림:…]으로만 표시된다.
            수식은 LaTeX로 쓰고 \\( \\) 안에 넣는다. 답은 반드시 주어진 도구 형식으로만 한다.""";

    private static final ObjectMapper JSON = new ObjectMapper();

    /** 문제 하나의 입력. answer는 정답지에서 찾은 최종 답(없으면 null) */
    public record ProblemInput(String id, String body, String answer, String explanation, boolean essay, boolean choice,
                               int subQuestions, String rubric) {
    }

    public record Typed(String subUnit, String name, String description) {
    }

    private final LlmClient llm;

    public AiTasks(LlmClient llm) {
        this.llm = llm;
    }

    // ---------- 대표 유형 추천 ----------

    public record UnitTypesResult(List<Typed> types, Response response) {
    }

    public UnitTypesResult unitTypes(StandardUnits.Unit unit, List<String> problemHeads) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,"required":["types"],"properties":{
                  "types":{"type":"array","minItems":1,"items":{"type":"object","additionalProperties":false,
                    "required":["subUnit","name","description"],"properties":{
                      "subUnit":{"type":"string"},"name":{"type":"string","minLength":2},"description":{"type":"string"}}}}}}""");
        ((ObjectNode) schema.at("/properties/types/items/properties/subUnit")).set("enum", strings(unit.subs()));
        StringBuilder u = new StringBuilder();
        u.append("중학교 ").append(unit.grade()).append("학년 중단원 \"").append(unit.name()).append("\"의 소단원: ")
                .append(String.join(", ", unit.subs())).append("\n\n");
        u.append("아래는 여러 교과서에서 뽑은 이 단원 문제들의 첫머리다(다른 단원 문제가 섞여 있으면 무시).\n");
        problemHeads.forEach(h -> u.append("- ").append(h).append('\n'));
        u.append("""

                할 일: 학원 내신 대비용 "대표 유형" 목록을 소단원마다 2~5개 만든다.
                - 유형은 풀이 방법이 같은 문제 묶음이다. 이름은 선생님이 바로 알아보는 짧은 말로(예: "다각형의 대각선의 개수").
                - description은 그 유형 문제가 무엇을 묻는지 한 줄.
                - 위 문제에 없더라도 이 소단원 내신에 자주 나오는 유형이면 넣어도 된다.""");
        Response r = call(new Request(Purpose.UNIT_TYPES, SONNET, SYSTEM, u.toString(), "unit_types", schema, 16000, "medium"));
        List<Typed> types = new ArrayList<>();
        r.output().path("types").forEach(t -> types.add(new Typed(t.path("subUnit").asText(), t.path("name").asText(),
                t.path("description").asText())));
        return new UnitTypesResult(List.copyOf(types), r);
    }

    // ---------- 난이도·유형 분류 ----------

    /** @param simple 계산·추론 없는 개념 확인 문제(O/X, 용어 빈칸 등). 시험지에서 뽑지 않는다(설계서 5장 B) */
    public record Classified(String subUnit, String type, boolean newType, String difficulty, boolean simple, String reason,
                             Response response) {
    }

    public Classified classify(ProblemInput p, StandardUnits.Unit unit, List<Typed> types, String model) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,"required":["subUnit","type","newType","difficulty","simple","reason"],"properties":{
                  "subUnit":{"type":"string"},"type":{"type":"string","minLength":2},"newType":{"type":"boolean"},"simple":{"type":"boolean"},
                  "difficulty":{"type":"string","enum":["하","중","상"]},"reason":{"type":"string"}}}""");
        ((ObjectNode) schema.at("/properties/subUnit")).set("enum", strings(unit.subs()));
        StringBuilder u = new StringBuilder();
        u.append("중단원: ").append(unit.name()).append("\n소단원과 대표 유형:\n");
        for (String sub : unit.subs()) {
            u.append("- ").append(sub).append(": ");
            u.append(String.join(", ", types.stream().filter(t -> t.subUnit().equals(sub)).map(Typed::name).toList()));
            u.append('\n');
        }
        appendProblem(u, p, true);
        u.append("""

                할 일:
                1. 이 문제가 속한 소단원을 위 목록에서 고른다.
                2. 유형을 그 소단원의 대표 유형에서 고른다. 맞는 유형이 없을 때만 새 유형 이름(짧게)을 쓰고 newType=true.
                3. 중학교 내신 기준 난이도를 정한다.
                   하: 개념·공식을 바로 한 번 쓰면 되는 문제
                   중: 두세 단계 풀이나 조건 해석이 필요한 문제
                   상: 여러 개념을 엮거나, 추론·설명(서술)이 필요하거나, 실수하기 쉬운 함정이 있는 문제
                4. simple: 계산이나 추론 없이 개념만 확인하는 단순 문제면 true.
                   예: O/X로 답하는 문제, 빈칸에 용어·기호만 채우는 문제, 정의를 그대로 묻는 문제.
                   식을 세우거나 값을 구해야 하면 쉬워도 false.
                5. reason에 판단 근거를 한 줄로.""");
        Response r = call(new Request(Purpose.CLASSIFY, model, SYSTEM, u.toString(), "classify", schema, 8000, "low"));
        JsonNode o = r.output();
        return new Classified(o.path("subUnit").asText(), o.path("type").asText(), o.path("newType").asBoolean(),
                o.path("difficulty").asText(), o.path("simple").asBoolean(), o.path("reason").asText(), r);
    }

    // ---------- 해설 요약·채점 기준 ----------

    /** 학생용 해설에 들어가면 안 되는 원문·정답지 이야기(지시문으로 다 막히지 않아 코드가 찾는다) */
    static final java.util.regex.Pattern META = java.util.regex.Pattern.compile(
            "정답지|풀이\\s*원문|원문에|제시되어|제시한다|제시된|풀이 과정(은|이)\\s*없");

    /** @param metaTalk 원문·정답지 이야기가 섞임 → 다시 만들고, 그래도 섞이면 확인 필요 */
    public record Summary(String summary, String rubric, Response response) {

        public boolean metaTalk() {
            return META.matcher(summary).find();
        }
    }

    public Summary summarize(ProblemInput p) {
        return summarize(p, 1);
    }

    /** @param attempt 2 이상이면 앞 요약에 원문·정답지 이야기가 섞여 다시 만드는 것(다른 요청이라 저장본을 쓰지 않음) */
    public Summary summarize(ProblemInput p, int attempt) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,"required":["summary","rubric"],"properties":{
                  "summary":{"type":"string","minLength":5},"rubric":{"type":"string"}}}""");
        StringBuilder u = new StringBuilder();
        appendProblem(u, p, true);
        if (p.rubric() != null && !p.rubric().isBlank()) {
            u.append("\n정답지 채점 기준(원문): ").append(p.rubric()).append('\n');
        }
        u.append("""

                할 일:
                1. summary: 정답지 풀이를 학생용 답지 해설로 2~4줄로 줄인다. 최종 답을 반드시 넣는다.
                   풀이에 없는 계산이나 주장을 더하지 않는다. 풀이에 다른 문제의 내용이 섞여 있으면 뺀다.
                   학생이 읽는 해설이므로 원문·정답지에 대한 말("정답지에는 답만 있다" 등)은 쓰지 않는다.
                2. rubric: 서술형이고 정답지 채점 기준이 없을 때만 단계별 채점 기준을 "단계 - 비율%" 줄로 쓴다(합 100%).
                   그 밖에는 빈 문자열.""");
        if (attempt > 1) {
            u.append("\n\n(다시 쓰기) 앞 요약에 원문·정답지에 대한 말이 섞였다. 풀이 내용과 최종 답만 쓴다.");
        }
        Response r = call(new Request(Purpose.SUMMARY, HAIKU, SYSTEM, u.toString(), "summary", schema, 8000, "low"));
        return new Summary(r.output().path("summary").asText(), r.output().path("rubric").asText(), r);
    }

    // ---------- 정답 찾기 보조(원문 인용) ----------

    /** @param quote 풀이 원문의 연속된 일부(코드가 확인), 못 찾았으면 null */
    public record Quote(String quote, boolean valid, String note, Response response) {
    }

    public Quote quoteAnswer(ProblemInput p) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,"required":["found","quote"],"properties":{
                  "found":{"type":"boolean"},"quote":{"type":"string"}}}""");
        StringBuilder u = new StringBuilder();
        u.append("문제:\n").append(p.body()).append("\n\n풀이 원문(정답지):\n<<<\n").append(p.explanation()).append("\n>>>\n");
        u.append("""

                할 일: 풀이 원문에서 이 문제의 최종 답에 해당하는 부분을 원문 글자 그대로 복사해 quote에 넣는다.
                - 한 글자도 바꾸거나 더하거나 빼지 않는다(공백·수식 기호까지 그대로).
                - 하위 문항이 여럿이면 하위 문항 답이 이어져 있는 연속된 한 구간을 고른다.
                - 답만 고르고 풀이 과정은 넣지 않는다. 등식이면 답이 되는 값 쪽만.
                - 답이 그림이거나 원문에 없으면 found=false, quote는 빈 문자열.""");
        Response r = call(new Request(Purpose.ANSWER_QUOTE, SONNET, SYSTEM, u.toString(), "answer_quote", schema, 8000, "low"));
        boolean found = r.output().path("found").asBoolean();
        String q = r.output().path("quote").asText().strip();
        if (!found || q.isEmpty()) {
            return new Quote(null, false, "AI가 못 찾음", r);
        }
        if (!p.explanation().contains(q)) {
            return new Quote(null, false, "원문에 없는 글자(인용 아님)", r);
        }
        if (!balanced(q)) {
            return new Quote(null, false, "수식 괄호가 맞지 않는 조각", r);
        }
        // 문장·계산식째 인용했으면 1단계 최종 답 규칙으로 값만 다시 뽑는다(결과도 원문의 연속된 일부)
        String value = com.mathworksheet.pdf.answer.FinalAnswer.extract(q).answer();
        if (value != null && !value.equals(q) && p.explanation().contains(value.replaceAll("^\\\\\\(|\\\\\\)$", ""))) {
            return new Quote(value, true, "원문 인용 확인, 규칙으로 값만", r);
        }
        return new Quote(q, true, "원문 인용 확인", r);
    }

    // ---------- 변형 생성 ----------

    public record Variant(String body, List<String> choices, List<String> answers, int choiceAnswer, String explanation,
                          String rubric, String changes, List<String> problems, Response response) {

        public String joinedAnswer() {
            return join(answers);
        }
    }

    public Variant variant(ProblemInput p, String type, int attempt, String feedback) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,
                 "required":["body","choices","answers","choiceAnswer","explanation","rubric","changes"],"properties":{
                  "body":{"type":"string","minLength":10},"choices":{"type":"array","items":{"type":"string"}},
                  "answers":{"type":"array","minItems":1,"items":{"type":"string","minLength":1}},
                  "choiceAnswer":{"type":"integer"},"explanation":{"type":"string","minLength":5},
                  "rubric":{"type":"string"},"changes":{"type":"string"}}}""");
        StringBuilder u = new StringBuilder();
        u.append("유형: ").append(type).append('\n');
        appendProblem(u, p, true);
        u.append("\n하위 문항 수: ").append(p.subQuestions()).append(p.choice() ? "\n객관식(보기 5개)\n" : "\n주관식\n");
        u.append("""

                할 일: 풀이 방법(유형)은 그대로 두고 숫자·조건만 바꾼 새 문제를 만든다(중학교 내신 수준).
                - 답은 정수, 간단한 분수, π를 포함한 간단한 식처럼 깔끔한 값이 되게 숫자를 고른다.
                - 원문의 문장 틀을 따라도 된다. 하위 문항 수는 원문과 같게 하고 body에 (1), (2)…로 쓴다.
                - 객관식이면 body에는 질문만 쓰고 choices에 보기 5개(정답 포함, 서로 다르고 그럴듯한 오답),
                  choiceAnswer에 정답 보기 번호(1~5), answers에는 정답 보기의 내용(번호 기호가 아니라)을 쓴다.
                  주관식이면 choices=[], choiceAnswer=0.
                - answers에 하위 문항별 답(하위 문항이 없으면 1개). 단위가 있으면 붙인다.
                - explanation은 2~4줄 풀이(최종 답 포함), changes는 원문에서 무엇을 바꿨는지 한 줄.
                - 서술형이면 rubric에 "단계 - 비율%" 줄(합 100%), 아니면 빈 문자열.
                - 그림이 꼭 있어야 풀 수 있는 문제로 만들지 않는다.
                - 직접 한 번 풀어서 답이 맞는지 확인하고 낸다.""");
        if (attempt > 1) {
            u.append("\n\n(").append(attempt).append("번째 시도) 앞 시도는 검산에서 떨어졌다: ").append(feedback)
                    .append("\n같은 실수를 하지 않게 숫자를 새로 골라 다시 만든다.");
        }
        Response r = call(new Request(Purpose.VARIANT, OPUS, SYSTEM, u.toString(), "variant", schema, 16000, "medium"));
        JsonNode o = r.output();
        List<String> choices = texts(o.path("choices"));
        List<String> answers = texts(o.path("answers"));
        Variant v = new Variant(o.path("body").asText(), choices, answers, o.path("choiceAnswer").asInt(),
                o.path("explanation").asText(), o.path("rubric").asText(), o.path("changes").asText(), List.of(), r);
        return new Variant(v.body(), v.choices(), v.answers(), v.choiceAnswer(), v.explanation(), v.rubric(), v.changes(),
                ruleProblems(p, v), r);
    }

    /**
     * 시험지용 변형(5단계). 2단계 측정용 {@link #variant}와 달리 상황(소재)도 바꾸고(사용자가 보여 준 학원 유사문제 시험지 방식,
     * 11-01), 표·자료를 새 숫자로 맞추고, 원문 그림을 보고 그림을 그대로 쓸지·그림 틀로 다시 그릴지·변형할 수 없는지 고른다.
     *
     * @param figures         원문 그림 PNG(없으면 빈 목록). 본문의 [그림:…] 표시와 같은 순서
     * @param templateCatalog 쓸 수 있는 그림 틀 설명(이름·숫자의 뜻·범위). 없으면 빈 문자열
     */
    public record SheetVariant(String figureMode, List<TemplateFigure> templates, String body,
                               List<String> choices, List<String> answers, int choiceAnswer, String explanation, String rubric,
                               String changes, List<String> problems, Response response) {

        public boolean impossible() {
            return "impossible".equals(figureMode);
        }

        /** AI 기록용: 쓴 그림 틀 이름들 */
        public String templateNames() {
            return String.join(",", templates.stream().map(TemplateFigure::name).toList());
        }

        public String joinedAnswer() {
            return join(answers);
        }
    }

    /** 그림 틀로 다시 그릴 그림 하나. body의 [그림:새그림n](n은 1부터, 목록 순서)에 들어간다 */
    public record TemplateFigure(String name, String params) {

        /** 본문 자리 표시 */
        public static String placeholder(int n) {
            return "[그림:새그림" + n + "]";
        }
    }

    /** @param avoid 이 원본으로 이미 만든 변형 본문(겹치지 않게 숫자·상황을 다르게 고른다) */
    public SheetVariant sheetVariant(ProblemInput p, String type, List<byte[]> figures, String templateCatalog, List<String> avoid,
                                     int attempt, String feedback) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,
                 "required":["figureMode","templates","body","choices","answers","choiceAnswer","explanation","rubric","changes"],
                 "properties":{
                  "figureMode":{"type":"string","enum":["none","reuse","template","impossible"]},
                  "templates":{"type":"array","items":{"type":"object","additionalProperties":false,"required":["name","params"],
                    "properties":{"name":{"type":"string"},"params":{"type":"string"}}}},
                  "body":{"type":"string"},"choices":{"type":"array","items":{"type":"string"}},
                  "answers":{"type":"array","items":{"type":"string"}},
                  "choiceAnswer":{"type":"integer"},"explanation":{"type":"string"},
                  "rubric":{"type":"string"},"changes":{"type":"string"}}}""");
        StringBuilder u = new StringBuilder();
        u.append("유형: ").append(type).append('\n');
        appendProblem(u, p, true);
        u.append("\n하위 문항 수: ").append(p.subQuestions()).append(p.choice() ? "\n객관식(보기 5개)\n" : "\n주관식\n");
        if (!figures.isEmpty()) {
            u.append("\n원문 그림 ").append(figures.size()).append("장을 함께 보냈다(본문의 [그림:…] 표시 순서대로).\n");
        }
        u.append("""

                할 일: 같은 유형의 유사 문제를 하나 만든다(중학교 내신 수준).
                - 묻는 것, 풀이 단계, 하위 문항 구성, 빈칸(□) 형식은 원문과 같게 한다. 하위 문항 수가 같아야 하고 body에 (1), (2)…로 쓴다.
                - 숫자와 함께 상황(소재·인물·단위)을 바꿔도 된다. 예: 학생들의 독서 시간 → 줄넘기 횟수, 빵집의 판매량 → 도서관의 방문자 수.
                  문장은 자연스러운 한국어 교과서 문체로 쓴다.
                - 표(도수분포표 등)나 자료 목록이 있으면 새 숫자로 다시 만들고, 표의 칸·자료의 개수·합계가 서로 맞게 한다(직접 세어 확인).
                  표는 원문과 같은 LaTeX 표 형식(\\begin{tabular} 등)으로 쓰고, 수식은 \\( \\) 안에 쓴다.
                - 답은 정수, 간단한 분수, π를 포함한 간단한 식처럼 깔끔한 값이 되게 숫자를 고른다.
                - 객관식이면 body에는 질문만 쓰고 choices에 보기 5개(정답 포함, 서로 다르고 그럴듯한 오답),
                  choiceAnswer에 정답 보기 번호(1~5), answers에는 정답 보기의 내용을 쓴다. 주관식이면 choices=[], choiceAnswer=0.
                - answers에 하위 문항별 답(하위 문항이 없으면 1개). 빈칸이 여러 개인 하위 문항은 빈칸 순서대로 쉼표로 이어 한 칸에 쓴다.
                  단위가 있으면 붙인다.
                - explanation은 2~4줄 풀이(최종 답 포함). changes는 원문에서 무엇을 바꿨는지 한 줄.
                - 서술형이면 rubric에 "단계 - 비율%" 줄(합 100%), 아니면 빈 문자열.
                - 그림(figureMode):
                  · none: 원문에 그림이 없다. 그림 없이 풀 수 있게 만든다.
                  · reuse: 원문 그림을 그대로 써도 맞는 문제다(그림 속 숫자·글자를 바꾸지 않음). body에 원문의 [그림:…] 표시를 같은 자리에 그대로 둔다.
                  · template: 그림 속 숫자를 바꿔야 하고 아래 그림 틀로 그릴 수 있다. 원문 그림마다 하나씩 templates에
                    {name: 틀 이름, params: 틀의 값(JSON 객체를 문자열로)}를 원문 그림 순서대로 넣고, body의 그림 자리에는
                    [그림:새그림1], [그림:새그림2]…를 쓴다(하위 문항마다 그림이 있으면 그림도 여러 개). 그림 속 표시(각도·길이·문자)는
                    새 숫자에 맞게 고른다. 원문처럼 그림에 있는 값은 본문에 되풀이하지 않는다(풀 때 학생과 검산자는 그림을 본다).
                  · impossible: 그림 속 숫자를 바꿔야 하는데 맞는 틀이 없다(그림 하나라도). 이때는 문제를 만들지 않고 body 등은 빈 값으로 둔다.
                  template가 아니면 templates는 빈 목록.
                - 직접 한 번 풀어서 답이 맞는지 확인하고 낸다.""");
        u.append("\n\n쓸 수 있는 그림 틀:\n").append(templateCatalog == null || templateCatalog.isBlank() ? "(없음)" : templateCatalog);
        if (avoid != null && !avoid.isEmpty()) {
            u.append("\n\n이 원본으로 이미 만든 변형(이것들과 숫자가 겹치지 않게 하고, 가능하면 상황·소재도 다르게 한다):\n");
            for (int i = 0; i < avoid.size(); i++) {
                String a = avoid.get(i);
                u.append(i + 1).append(". ").append(a.length() > 400 ? a.substring(0, 400) + "…" : a).append('\n');
            }
        }
        if (attempt > 1) {
            u.append("\n\n(").append(attempt).append("번째 시도) 앞 시도는 검산에서 떨어졌다: ").append(feedback)
                    .append("\n같은 실수를 하지 않게 숫자를 새로 골라 다시 만든다.");
        }
        Response r = call(new Request(Purpose.VARIANT, OPUS, SYSTEM, u.toString(), "sheet_variant", schema, 16000, "medium", figures));
        JsonNode o = r.output();
        List<TemplateFigure> templateFigures = new ArrayList<>();
        o.path("templates").forEach(t -> templateFigures.add(new TemplateFigure(t.path("name").asText(), t.path("params").asText())));
        SheetVariant v = new SheetVariant(o.path("figureMode").asText(), List.copyOf(templateFigures),
                o.path("body").asText(), texts(o.path("choices")), texts(o.path("answers")),
                o.path("choiceAnswer").asInt(), o.path("explanation").asText(), o.path("rubric").asText(),
                o.path("changes").asText(), List.of(), r);
        List<String> problems = v.impossible() ? List.of()
                : ruleProblems(p, new Variant(v.body(), v.choices(), v.answers(), v.choiceAnswer(), v.explanation(), v.rubric(),
                        v.changes(), List.of(), r));
        problems = new ArrayList<>(problems);
        if (!v.impossible()) {
            if (v.body().isBlank()) {
                problems.add("본문이 비어 있음");
            }
            if (v.explanation().isBlank()) {
                problems.add("해설이 비어 있음");
            }
            if ("template".equals(v.figureMode())) {
                if (v.templates().isEmpty()) {
                    problems.add("그림 틀이 없음(templates가 비어 있음)");
                }
                for (int i = 1; i <= v.templates().size(); i++) {
                    if (!v.body().contains(TemplateFigure.placeholder(i))) {
                        problems.add("body에 " + TemplateFigure.placeholder(i) + " 자리가 없음");
                    }
                }
            }
        }
        return new SheetVariant(v.figureMode(), v.templates(), v.body(), v.choices(), v.answers(),
                v.choiceAnswer(), v.explanation(), v.rubric(), v.changes(), List.copyOf(problems), r);
    }

    /** 규칙 검사(설계서 5장 확인 필요 기준의 변형 행) */
    static List<String> ruleProblems(ProblemInput p, Variant v) {
        List<String> out = new ArrayList<>();
        if (p.choice()) {
            if (v.choices().size() != 5) {
                out.add("보기가 5개가 아님");
            } else if (v.choices().stream().map(c -> c.replaceAll("\\s", "")).distinct().count() != 5) {
                out.add("보기가 겹침");
            }
            if (v.choiceAnswer() < 1 || v.choiceAnswer() > 5) {
                out.add("정답 보기 번호가 1~5가 아님");
            }
        } else if (!v.choices().isEmpty()) {
            out.add("주관식인데 보기가 있음");
        }
        if (v.answers().size() != Math.max(1, p.subQuestions())) {
            out.add("답 개수가 하위 문항 수와 다름");
        }
        if (v.body().replaceAll("\\s", "").equals(p.body().replaceAll("\\s", ""))) {
            out.add("원문과 같음");
        }
        if (!balanced(v.body()) || v.choices().stream().anyMatch(c -> !balanced(c))) {
            out.add("수식 괄호가 맞지 않음");
        }
        return out;
    }

    // ---------- 독립 풀이 ----------

    public record Solved(List<String> answers, int choiceAnswer, String work, Response response) {

        public String joinedAnswer() {
            return join(answers);
        }
    }

    /** 정답을 보여주지 않고 푼다. choices가 있으면 객관식 */
    public Solved solve(String body, List<String> choices, int subQuestions) {
        return solve(body, choices, subQuestions, List.of());
    }

    /** @param figures 문제 그림 PNG(변형 검산: 학생이 보는 그림과 같은 것). 없으면 빈 목록 */
    public Solved solve(String body, List<String> choices, int subQuestions, List<byte[]> figures) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,"required":["work","answers","choiceAnswer"],"properties":{
                  "work":{"type":"string"},"answers":{"type":"array","minItems":1,"items":{"type":"string"}},
                  "choiceAnswer":{"type":"integer"}}}""");
        StringBuilder u = new StringBuilder("문제:\n").append(body).append('\n');
        if (!choices.isEmpty()) {
            for (int i = 0; i < choices.size(); i++) {
                u.append("①②③④⑤".charAt(Math.min(i, 4))).append(' ').append(choices.get(i)).append('\n');
            }
        }
        if (!figures.isEmpty()) {
            u.append("\n문제의 그림 ").append(figures.size()).append("장을 함께 보냈다(본문의 [그림:…] 표시 순서대로). 그림 속 숫자·표시를 읽어 푼다.\n");
        }
        u.append("\n하위 문항 수: ").append(Math.max(1, subQuestions)).append("""

                할 일: 이 문제를 직접 풀어 정확한 답을 낸다.
                - work에 핵심 풀이를 2~4줄로 먼저 쓴다.
                - answers에 하위 문항별 답을 차례로(하위 문항이 없으면 1개). 단위가 있으면 붙인다.
                - answers에는 답만 쓴다(근거·설명·괄호 속 계산 없이).
                - "다음 중 ~인 것을 모두 고르시오"처럼 항목을 고르는 문제는 고른 항목 번호를 answers 한 칸에 "(1), (3)"처럼 쓴다.
                - 보기가 있으면 choiceAnswer에 정답 보기 번호(1~5), 없으면 0.""");
        Response r = call(new Request(Purpose.SOLVE, SONNET, SYSTEM, u.toString(), "solve", schema, 16000, "medium", figures));
        return new Solved(texts(r.output().path("answers")), r.output().path("choiceAnswer").asInt(), r.output().path("work").asText(), r);
    }

    // ---------- 본문 대조(확인 필요 표시만) ----------

    /** @param kind 빠짐·바뀜·섞임·잘림 */
    public record BodyDiff(String original, String stored, String kind) {
    }

    /** 다른 곳이 없으면 same. AI가 쓴 원본 글은 확인 필요 사유에만 쓰고 본문에 넣지 않는다(절대 원칙 1·2) */
    public record BodyCheck(boolean same, List<BodyDiff> diffs, Response response) {

        public boolean differs() {
            return !same && !diffs.isEmpty();
        }
    }

    static final String BODY_CHECK_SYSTEM = """
            너는 한국 중학교 수학 학원에서 내신 시험지를 만드는 프로그램의 보조다.
            프로그램은 출판사 PDF에서 문제 글을 자동으로 읽어 저장한다. 너는 저장한 글이 원본과 다른 곳을 찾아 알리기만 한다.
            글을 고쳐 쓰지 않는다. 답은 반드시 주어진 도구 형식으로만 한다.""";

    /**
     * 원본 쪽에서 문제 부분을 자른 그림과 저장 본문(Word에 찍히는 글)을 비교한다(설계서 5장 B, 11-03 결정).
     *
     * @param pageImages 문제가 걸친 쪽마다 문제 부분 그림(PNG). 위치를 모르면 쪽 전체
     * @param model      기본 Sonnet(11-07 시험으로 사용자 결정, PickedAiJobs.checkModel)
     */
    public BodyCheck bodyCheck(String number, String body, List<byte[]> pageImages, String model) {
        ObjectNode schema = schema("""
                {"type":"object","additionalProperties":false,"required":["same","diffs"],"properties":{
                  "same":{"type":"boolean"},
                  "diffs":{"type":"array","maxItems":5,"items":{"type":"object","additionalProperties":false,
                    "required":["original","stored","kind"],"properties":{
                      "original":{"type":"string"},"stored":{"type":"string"},
                      "kind":{"type":"string","enum":["빠짐","바뀜","섞임","잘림"]}}}}}}""");
        StringBuilder u = new StringBuilder();
        u.append("원본 쪽에서 ").append(number == null ? "" : number + "번 ").append("문제 부분을 자른 그림 ")
                .append(pageImages.size()).append("장을 함께 보냈다. 아래는 프로그램이 그 문제에서 읽어 저장한 글이다.\n\n저장한 글:\n")
                .append(body).append('\n');
        u.append("""

                할 일: 저장한 글이 원본 그림의 그 문제와 다른 곳을 찾는다.
                다르다고 볼 것:
                - 글자·낱말·숫자·기호가 빠지거나 바뀜(빠짐, 바뀜)
                - 수식의 값이나 모양이 다름: 분수의 위아래, 지수, 각도, 부호, 문자(바뀜)
                - 다른 문제나 옆 칸의 글(예: 다음 번호 문제, 읽을거리 상자)이 섞임(섞임)
                - 문장이나 보기가 중간에 끊김(잘림)
                다르다고 보지 않을 것:
                - 수식을 LaTeX로 적은 표기 차이(예: \\frac{1}{2}와 그림 속 분수 모양은 같다)
                - 띄어쓰기·줄바꿈·문장 부호 위치 차이
                - [그림:…] 표시(그림이 들어갈 자리), 그림 속 글자가 저장한 글에 없는 것
                - 빈칸 상자(□)가 비어 있거나 밑줄로 보이는 것
                - 문제 번호, 난이도 표시, 쪽 머리말·꼬리말이 저장한 글에 없는 것
                - 보기 번호 모양(①과 (1))
                그림에 다른 문제도 함께 보이면 저장한 글과 같은 문제만 비교한다.
                diffs: 다른 곳마다 original(원본에 보이는 글, 짧게), stored(저장한 글의 해당 부분, 짧게), kind. 없으면 빈 목록.
                same: 다른 곳이 없으면 true. 확실하지 않은 차이는 넣지 않는다.""");
        Response r = call(new Request(Purpose.BODY_CHECK, model, BODY_CHECK_SYSTEM, u.toString(), "body_check", schema, 4000, "low",
                pageImages));
        List<BodyDiff> diffs = new ArrayList<>();
        r.output().path("diffs").forEach(d -> diffs.add(new BodyDiff(d.path("original").asText(), d.path("stored").asText(),
                d.path("kind").asText())));
        return new BodyCheck(r.output().path("same").asBoolean(), List.copyOf(diffs), r);
    }

    // ---------- 공용 ----------

    private Response call(Request r) {
        Response res = llm.call(r);
        List<String> errors = JsonSchemaCheck.errors(r.schema(), res.output());
        if (!errors.isEmpty()) {
            throw new LlmException("AI 답이 형식에 맞지 않습니다(" + r.purpose().label + "): " + String.join("; ", errors));
        }
        return res;
    }

    private static void appendProblem(StringBuilder u, ProblemInput p, boolean withExplanation) {
        u.append("\n문제").append(p.essay() ? "(서술형)" : "").append(":\n").append(p.body()).append('\n');
        if (p.answer() != null) {
            u.append("\n정답(정답지): ").append(p.answer()).append('\n');
        }
        if (withExplanation && p.explanation() != null && !p.explanation().isBlank()) {
            String e = p.explanation();
            u.append("\n풀이(정답지 원문):\n").append(e.length() > 1500 ? e.substring(0, 1500) + "…" : e).append('\n');
        }
    }

    static String join(List<String> answers) {
        if (answers.size() == 1) {
            return answers.getFirst();
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < answers.size(); i++) {
            // 답 칸에 이미 "(1)"을 붙여 썼으면 한 번만
            String a = answers.get(i).strip().replaceFirst("^[(（]\\s*" + (i + 1) + "\\s*[)）]\\s*", "");
            sb.append(i == 0 ? "" : " ").append('(').append(i + 1).append(") ").append(a);
        }
        return sb.toString();
    }

    static boolean balanced(String s) {
        int open = 0;
        for (int i = 0; i + 1 < s.length(); i++) {
            if (s.charAt(i) == '\\' && s.charAt(i + 1) == '(') {
                open++;
            } else if (s.charAt(i) == '\\' && s.charAt(i + 1) == ')') {
                open--;
                if (open < 0) {
                    return false;
                }
            }
        }
        long braces = s.chars().filter(c -> c == '{').count() - s.chars().filter(c -> c == '}').count();
        return open == 0 && braces == 0;
    }

    private static ObjectNode schema(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ArrayNode strings(List<String> values) {
        ArrayNode a = JSON.createArrayNode();
        values.forEach(a::add);
        return a;
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return List.copyOf(out);
    }

    /** 리포트용: 용도별 모델 */
    public static Map<String, String> models() {
        return Map.of("분류", HAIKU + " (비교 " + SONNET + ")", "대표 유형", SONNET, "해설 요약", HAIKU, "정답 인용", SONNET,
                "변형 생성", OPUS, "독립 풀이", SONNET, "본문 대조", SONNET + " (11-07 시험으로 결정)");
    }
}
