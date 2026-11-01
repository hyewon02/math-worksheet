# 수학 시험지 자동 생성 프로그램

## 1. 프로젝트 개요

학원 PC 한 대에서 돌아가는 웹 프로그램. 출판사 디지털 PDF(교과서·문제집 + 정답지) → 글자 층·Mathpix PDF 변환 → 문제 자동 분리·정답 매칭·그림 추출 → AI 분류(난이도·유형)·해설 요약 → 문제은행 → 기준 교과서의 시험 범위에서 자동 선택(+AI 변형) → 미리보기("확인 필요"만 확인) → Word 시험지·답지. 대상은 중1~중3 내신.

- 설계서: [docs/design.md](docs/design.md)(v2). 모든 결정의 기준이다. 작업 전에 해당 장을 읽는다. 이전 설계서(사진·검수 방식)는 [docs/archive/design-v1.md](docs/archive/design-v1.md)이며 Word 생성(8장)·운영(10장) 세부는 여기를 따른다.
- 선생님용 안내: [docs/형식 파일 만들기 프롬프트.md](docs/형식%20파일%20만들기%20프롬프트.md)

## 2. 절대 원칙

1. **원본 본문 불변**: 원본 문제의 본문·보기는 Mathpix 변환 결과 그대로 저장한다. 자동으로 정리·보정·교정하는 코드를 만들지 않는다(코드도 AI도). 본문이 바뀌는 곳은 문제 고치기 팝업에서 사람이 고칠 때뿐이다. Mathpix 원문(PdfConversion, 기존 OcrResult)은 읽기 전용이다. PDF 글자 층은 종류 판정(보기/하위 문항, 번호/답 경계)에만 쓰고 본문 글자를 바꾸는 데 쓰지 않는다.
2. **LLM은 정해진 용도로만**: LLM은 `LlmClient` 인터페이스 하나로만 부른다. 허용 용도는 난이도(책 표시가 없을 때)·유형 분류, 표준 단원·대표 유형 추천, 목차 해석, 해설 요약, 서술형 채점 기준(정답지에 없을 때), 변형 문제 생성, 독립 풀이, 정답 찾기 보조(해설 원문 인용)뿐이다. 원본 본문·보기와 정답지의 정답을 LLM으로 바꾸지 않는다. 결과는 JSON 스키마로 검증하고, AI가 새로 쓴 것(해설 요약, 변형)은 원본과 구분해 저장·표시한다. 문제 선택은 규칙 코드가 한다.
3. **API 키 비노출**: Mathpix 키는 `MathpixCredentialsProvider`, LLM 키는 같은 방식의 키 제공자로만 읽는다. 코드·설치 파일·로그·테스트 픽스처에 키를 넣지 않는다. 화면에는 `••••1234`로 가린다.
4. 외부 통신은 Mathpix와 LLM API 두 곳뿐이다. Mathpix에는 필요한 쪽만 보내고 `improve_mathpix=false`, 받은 뒤 서버 결과를 지운다.

## 3. 저장소 구조

```
backend/     Spring Boot 3 + Java 21 (Gradle). 패키지 com.mathworksheet
frontend/    React + Vite + TypeScript. 빌드 결과는 backend/src/main/resources/static/
worksheet/   형식 파일(templates), Lua 필터(filters), 샘플 원고(samples)의 단일 원본. Gradle이 리소스로 복사
samples/     개발용 샘플. pdf/{학년}/{종류_출판사}/{문제|정답}/(v2), pages·labels(v1 사진). git 제외
output/      에이전트 중간 산출물. git 제외
docs/        설계서(design.md v2, archive/design-v1.md), 원고 형식, 선생님용 문서, 개발 일지(devlog/)
.claude/     스킬, 서브에이전트(v2 구성은 설계서 16장)
```

런타임 데이터는 `%APPDATA%\MathWorksheet\`(db, images, books, templates, work, logs, config)에 저장된다. 경로는 `AppPaths`로만 얻는다.

## 4. 빌드·실행·테스트

```bash
# 백엔드 (Java 21은 Gradle 툴체인이 자동으로 받는다)
cd backend && ./gradlew test          # 테스트
cd backend && ./gradlew bootRun       # http://localhost:8080

# 프론트엔드
cd frontend && npm install
cd frontend && npm run dev            # http://localhost:5173 (/api는 8080으로 프록시)
cd frontend && npm run build          # backend static 폴더로 출력

# 전체 빌드·테스트 요약
bash .claude/skills/build-test/scripts/run_tests.sh
```

- 개발자 Mathpix 키: `backend/application-local.yml.example`을 `application-local.yml`로 복사하거나 환경 변수 `MATHPIX_APP_ID`, `MATHPIX_APP_KEY`. LLM 키도 같은 방식(구현 시 추가).
- 키 우선순위: 설정 화면(settings.json) > application-local.yml > 환경 변수.
- Pandoc은 개발 PC의 PATH에 있어야 한다. 배포 시에는 설치 파일에 pandoc.exe를 포함한다.
- Node는 22.14 이상을 쓴다. 22.13 이하는 한글 경로에서 크래시한다.

## 5. 코딩 규칙

- Java 21, 패키지는 기능별(`pdf`, `book`, `storage`, `problem`, `worksheet`, `ai` …), 그 안에서 controller / service / repository 계층.
- 스키마 변경은 Flyway(`backend/src/main/resources/db/migration/V{n}__설명.sql`)로만 한다. `ddl-auto`는 `validate`.
- 동시 수정이 있는 엔티티(Problem 등)는 `@Version` 낙관적 잠금.
- PDF 변환, LLM, 이미지 저장소는 인터페이스(`PdfConverter`, `LlmClient`, `ImageStorage`) 뒤에 둔다. 테스트와 개발 재생은 가짜·재생 구현을 쓴다.
- 출판사별 차이는 출판사 설정(Publisher)으로 흡수한다. 코드에 출판사 이름 분기를 넣지 않는다.
- 기능 코드는 테스트와 함께 커밋한다. 테스트 이름은 한국어로 동작을 설명한다.
- 화면 문구는 한국어, 선생님이 이해하는 말로 쓴다(LaTeX, Spring 같은 용어 금지).
- 화면은 1366px 노트북에서도 쓸 수 있어야 한다.

## 6. 작업 절차

설계서 11장 로드맵 순서로 진행한다. 단계마다:

1. 설계서 해당 장과 완료 기준을 읽고 작업 목록을 만들어 **사용자 승인**을 받는다.
2. 구현 → build-test 실행. 실패하면 고쳐서 재실행, 3회 실패하면 원인과 선택지를 보고한다.
3. 산출물 자기 검증(미리보기, 리포트) 후 완료 기준 충족 여부를 보고하고 사용자 확인을 받는다.
4. 개발 일지 `docs/devlog/YYYY-MM-DD-주제.md`를 쓰고 `docs/devlog/README.md` 목록에 추가한다. 백엔드 포트폴리오·면접 참고용이므로 결정 이유, 고려한 대안, 겪은 문제(증상→원인→해결), 예상 면접 질문을 남긴다. 양식은 `docs/devlog/README.md`.

현재 단계: **v2 로드맵 5단계(변형 문제와 그림 틀) 진행 중** — 사용자 지시(11-01): 남은 작업 모두, 비용은 너무 많지 않으면 OK(5단계 AI 약 $5 이내로 잡음, 지금까지 약 $0.8), 사용자가 보여 준 학원 "유사문제 1회·2회" 사진을 변형 참고(상황·소재도 바꿈, 표·자료 새 숫자로, □ 유지, 문제 위 유형 이름, 회차). 완료: 5-1 AI 변형(`com.mathworksheet.variant`: VariantService 생성·독립 풀이 검산·저장, VariantJobs 저장본 재사용·동시 처리, API `/api/compose/representatives|variants`, 화면 변형 포함·유형 변형 연습지·다른 변형으로 바꾸기), 5-2 그림 틀 7개(`figuretemplate`, docx-builder)·회차 제목/유형 이름(V8, 필수 스타일 18개), 5-3 변형에 그림 틀 연결(그림 여러 장 `[그림:새그림n]`). 남은 과제 처리: 책 AI 동시 호출·책당 상한 문제 수에 맞춤, 올리기 800MB, "(1) (2)"만 남은 정답은 확인 필요, 표준 단원 중1~3, 비슷한 유형 이름 합치기, 동아 객관식 0개는 원래 없음(확인). 진행 중이었던 것(11-01 컴퓨터 꺼짐): ① docx-builder에 원 하나에 부채꼴 여러 개 `circle_sectors` 틀 요청(미완·미커밋일 수 있음 — git status 확인) ② 유형 연습지 Word 시험(`output/stage5-check/`, 스크립트는 대화 기록) — 역변환 불일치 원인(AI 변형의 `^\circ`)을 고침(새로 만드는 변형만 적용, 이미 저장된 샘플 변형 291·293·353은 그대로라 다시 만들거나 고쳐야 함). 다음: 연습지 Word 다시 만들어 불일치 0 확인 → 사용자 인쇄 확인 → 설계서 14장(그림 틀은 SVG 대신 Java2D, 필수 스타일 18개, 변형 지시문 변경)·개발 일지. 리포트 `output/variant-eval/summary.md`(run1~4). 남은 것: 문제집 샘플 시험(샘플 없음), 이미 등록한 샘플 책은 새 규칙(보기 나누기 등) 전이라 다시 분석해야 적용. 이전: 3단계(책 등록 흐름)는 10-29 완료(사용자 확인). `com.mathworksheet.book`(BookImportService·BookAnalyzer·BookAiStep·BookImportWorker, API `/api/books`), 화면 책·책 등록·설정 키. 샘플 3권 217문제 등록(리포트 `output/stage3-run/summary.md`). 개발용 재생: `--app.pdf.converter=replay --app.pdf.replay-dir=…/output/pdf-eval/cache`. 2단계(AI 품질 검증)는 10-29 완료(선생님 확인은 사용자 지시로 맞음 처리). 2단계는 `com.mathworksheet.ai`(LlmClient·Claude 구현·키 제공자·AiTasks·AnswerCompare) + `./gradlew aiTool` CLI, 리포트 `output/ai-eval/20261029-full/summary.md`(누적 LLM 비용 약 $1.9). 1단계는 10-27 완료(사용자 확인). 0단계 정리는 10-27 완료(태그 `v1-photo`에 사진 방식 보관). 1단계는 `com.mathworksheet.pdf`(inspect·convert·layout·split·answer·figure) + `./gradlew pdfTool` CLI로, DB·화면 없이 교과서 3곳 4파일을 쟀다(분리 97.3%, 정답지 답 찾음 100%, 최종 답 규칙 추출 73.7%, 본문 원문 대조 불일치 0, Mathpix 누적 148쪽, 리포트 `output/pdf-eval/20261027-225307/summary.md`). 라벨(`samples/labels-pdf/`)은 사람 확인 안 함. Mathpix 실제 단가는 PDF 쪽당 $0.005(10-27 확인). 문제집 샘플은 없이 진행한다(교과서와 같은 규칙). v2 데이터 모델(Flyway V5)은 3단계 시작 때 만들고 그때 v1 흔적(DB 테이블, Problem의 검수 상태·태그·휴지통, Mathpix v3/text·`OcrCli`·`ProblemSplitter`, 휴지통 화면)을 정리한다. 문제은행 화면의 원본 보기·본문 고치기·복제해서 변형 버튼은 4단계 문제 고치기 팝업과 함께 되살린다.

- 화면 테스트: `cd frontend && npm test`(Vitest). build-test가 함께 돌린다. 화면 캡처는 Chrome 헤드리스(Edge 헤드리스는 빈 화면이 나옴).
- 샘플 데이터로 실행: `./gradlew bootRun --args='--spring.profiles.active=dev'`(문제은행이 비어 있으면 `worksheet/samples/sample-01.problems.json` 12문제를 넣는다)
- Mathpix 측정: 호출 전 쪽 수와 예상 비용을 사용자에게 확인받는다. 실행마다 쪽 수 상한을 두고, "파일 해시 + 쪽" 캐시(`output/pdf-eval/cache/`)로 같은 쪽을 다시 변환하지 않는다. Mathpix·LLM을 부르는 테스트는 가짜 서버만 쓴다.
- PDF 측정 스킬: `pdf-inspect`·`mathpix-pdf`·`pdf-split-eval`·`answer-eval`·`figure-render`(모두 `./gradlew pdfTool` 호출). 개발용 일괄 실행은 `output/pdf-eval/tools/full_run.sh <출력> [split|answers|figures|all]`(저장된 변환만 재생). 결과는 `output/pdf-eval/{실행ID}/summary.md`.
- AI 측정: 호출 전 호출 수와 예상 비용을 사용자에게 확인받는다. `ai-eval` 스킬(`--limit`으로 시험 실행, `--replay`는 저장본만), 저장본 `output/ai-eval/cache/`, 실행마다 호출 수·달러 상한.
- 원고 조립 회귀: `ManuscriptGoldenTest`가 DB → 원고 결과를 `sample-01.md`와 글자 단위로 비교한다. 기대값(원고)을 고치지 말고 조립 코드를 고친다.

## 7. 스킬·서브에이전트 호출 규칙

| 상황 | 사용 |
| --- | --- |
| 코드 변경 후 항상 | build-test |
| 본문 저장·조립·변환 경로 코드 변경 | text-integrity |
| PDF 구조·변환·분리·정답 매칭·그림 품질 측정, 분리·매칭 규칙이나 출판사 설정 변경 | pdf-evaluator 서브에이전트(pdf-inspect, mathpix-pdf, pdf-split-eval, answer-eval, figure-render) |
| AI 분류·요약·변형 품질 측정, 모델·프롬프트 변경 | ai-evaluator 서브에이전트(ai-eval) |
| 형식 파일·Lua 필터·원고 조립·답지(해설·채점 기준·난이도 표)·그림 배치·그림 틀 | docx-builder 서브에이전트(docx-build, roundtrip-verify, template-lint, docx-preview) |

- v1 사진용 스킬 `mathpix-ocr`·`split-eval`은 3단계 v1 정리 때 지운다(지금은 쓰지 않음).
- 서브에이전트끼리는 직접 호출하지 않는다. 메인이 조율한다.
- 서브에이전트에는 경로와 짧은 변경 요구만 인라인으로 넘기고, 결과는 `summary.md` 경로와 한 줄 결론으로 받는다.

## 8. 중간 산출물 규칙

- 위치: `/output/{에이전트}/{실행ID}/`. 실행ID는 `YYYYMMDD-HHMMSS`.
- PDF 평가: `/output/pdf-eval/{실행ID}/summary.md`, `split.json`, `answers.json`, `errors.json`. Mathpix 원문 캐시는 `/output/pdf-eval/cache/{파일해시16}_p{쪽}/`
- AI 평가: `/output/ai-eval/{실행ID}/summary.md`, `results.json`
- Word 생성: `/output/docx/{실행ID}/*.docx`, `verify.json`, `preview/*.png`, `summary.md`
- 테스트 요약: `/output/tests/{실행ID}.md`
- 런타임 데이터(`%APPDATA%`)와 섞지 않는다.

## 9. 에스컬레이션 기준

다음은 직접 판단하지 말고 반드시 사용자에게 확인한다.

- Mathpix 원문이나 샘플 라벨을 "올바르게" 고치는 것
- 역변환 비교 실패를 정규화 규칙을 넓혀 덮는 것
- 테스트 기대값을 실제 결과에 맞춰 바꾸는 것
- 설계서와 다른 결정(스택, 데이터 모델, 화면 흐름 변경)
- 비용이 드는 실행(Mathpix 변환, LLM 호출): 실행 전 쪽 수·호출 수와 예상 비용
- LLM 모델·프롬프트 변경, AI 결과를 원본처럼(구분 없이) 저장하려는 경우
- Mathpix·LLM 키·결제 문제, 분리·정답 매칭 정확도가 낮을 때
- 같은 실패가 3회 반복될 때

## 10. 금지 사항

- 원본 문제 본문 자동 정리·보정 코드(공백 정리, 오탈자 교정, 수식 "정규화" 저장 포함). 정규화는 역변환 **비교용**으로만 쓴다.
- 허용 용도(2장 2) 밖의 LLM 사용, LLM으로 원본 본문·보기·정답지 정답을 바꾸는 코드
- Mathpix·LLM API 외 외부 통신
- 코드에 출판사 이름으로 분기하는 것(출판사 설정으로 처리)
- API 키를 코드·로그·커밋에 남기는 것
- Mathpix 외부 이미지 링크 저장(mmd의 `cdn.mathpix.com` 링크는 지우고 그림은 PDF에서 직접 렌더링)
- `/samples`, `/output`, `application-local.yml` 커밋
- Flyway 없이 스키마 변경, 이미 적용된 마이그레이션 파일 수정
