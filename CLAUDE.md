# 수학 시험지 자동 생성 프로그램

## 1. 프로젝트 개요

학원 PC 한 대에서 돌아가는 웹 프로그램. 출판사 디지털 PDF(교과서·문제집 + 정답지) → 글자 층·Mathpix PDF 변환 → 문제 자동 분리·정답 매칭·그림 추출 → AI 분류(난이도·유형)·해설 요약 → 문제은행 → 기준 교과서의 시험 범위에서 자동 선택(+AI 변형) → 미리보기("확인 필요"만 확인) → Word 시험지·답지. 대상은 중1~중3 내신.

- 설계서: [docs/design.md](docs/design.md)(v2). 모든 결정의 기준이다. 작업 전에 해당 장을 읽는다. 이전 설계서(사진·검수 방식)는 [docs/archive/design-v1.md](docs/archive/design-v1.md)이며 Word 생성(8장)·운영(10장) 세부는 여기를 따른다.
- 선생님용 안내: [docs/형식 파일 만들기 프롬프트.md](docs/형식%20파일%20만들기%20프롬프트.md)
- **배포·운영 기준(11-03 결정, 설계서 10장·14장)**: 학원은 설치형(서버비 0원, 내부 접속, 로그인 없음)으로 쓰고 클라우드에 올리지 않는다. 개발자는 2027년 2월 초까지 인수인계하고 이후 완전히 손을 떼므로, 학원이 개발자 없이 계속 쓰고 돈 나가는 곳(Mathpix, LLM)을 쉽게 끊을 수 있어야 한다. 6단계 판단은 이 기준으로 한다. 포트폴리오용 공개 데모는 인수인계 후 개발자 본인 계정에 따로 만들고, 직접 만든 PDF만 쓴다.

## 2. 절대 원칙

1. **원본 본문 불변**: 원본 문제의 본문·보기는 Mathpix 변환 결과 그대로 저장한다. 자동으로 정리·보정·교정하는 코드를 만들지 않는다(코드도 AI도). 본문이 바뀌는 곳은 문제 고치기 팝업에서 사람이 고칠 때뿐이다. Mathpix 원문(PdfConversion, 기존 OcrResult)은 읽기 전용이다. PDF 글자 층은 종류 판정(보기/하위 문항, 번호/답 경계)과 전사 경고에 쓰고 저장 본문을 바꾸는 데 쓰지 않는다. 예외는 Word 원고를 만들 때의 표시 보정뿐이다: Mathpix 빈칸 위치에 □ 넣기, 글자 층 근거가 있는 낱말 중간 공백 빼기(설계서 8장, 11-03 사용자 결정). 저장 본문·원문은 그대로이고 AI는 쓰지 않는다.
2. **LLM은 정해진 용도로만**: LLM은 `LlmClient` 인터페이스 하나로만 부른다. 허용 용도는 난이도(책 표시가 없을 때)·유형 분류, 표준 단원·대표 유형 추천, 목차 해석, 해설 요약, 서술형 채점 기준(정답지에 없을 때), 변형 문제 생성, 독립 풀이, 정답 찾기 보조(해설 원문 인용), 본문 대조(확인 필요 표시만, 고친 글을 저장하지 않음)뿐이다. 원본 본문·보기와 정답지의 정답을 LLM으로 바꾸지 않는다. 결과는 JSON 스키마로 검증하고, AI가 새로 쓴 것(해설 요약, 변형)은 원본과 구분해 저장·표시한다. 문제 선택은 규칙 코드가 한다.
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

현재 단계: **v2 로드맵 5.5단계(콴다조교 비교 개선) 진행 중** — 5.5-A(직접 고르기 화면: 카드 → 자세히 → 수정, 칩, 여러 문제 선택, `ProblemChecks`, 문제 나누기)는 11-03 구현, 사용자 "좋아" 확인(11-05). 화면 디자인 정리(`index.css` 토큰, Pretendard 함께 넣음)는 사용자 "딱 좋아" 확인(11-05). 5.5-B(정답지 읽기 수정)와 5.5-1(그림 cm 저장, V9 `width_cm`)은 11-05 구현, 재등록 측정 `output/compare-qanda/run3/summary.md`, 사용자 확인 전. 5.5-2(`DisplayEdits`, V10 `display_edits`, 보기 상자, □ 한글 글꼴)도 11-05 구현, 측정 `output/pdf-eval/20261105-display/`, 재등록 `output/compare-qanda/run4/`, 사용자 확인 전. 5.5-3(오른쪽 그림: 원고 `.side` → Lua `SideFigure` 표, 재등록 `output/compare-qanda/run5/`)도 11-05 구현, 사용자 확인 전. 한글 확인은 사용자가 할 수 없어 건너뜀(미해결, 늦어도 6-7 학원 설치 때 확인). 5.5-4 무료 글자 대조(`TextLayerCheck`, 측정 `output/pdf-eval/20261105-textcheck/`)도 11-05 구현, 사용자 확인 전. 5.5-5 뽑힌 문제 AI 작업(`com.mathworksheet.pickai`, V11 `explanation_source`·`body_checked_at`, 미리보기에 들어오면 자동, 본문 대조 Sonnet 사용자 결정)도 11-07 구현, 시험 `output/compare-qanda/run6/summary.md`, 사용자 확인 전. 5.5-6 비교 2차(11-07~08): 사람이 고친 시간 23분 → 고치기 창 수정(시험지 반영 버그, 수식 단추, 정답지 보기 V12, 그림 크기 단추 V13) 뒤 10분, `output/compare-qanda/run7/summary.md`. 그림 정답은 사용자 결정으로 그림 대신 답지에 '그림으로 답하는 문제: 정답지 해설 참고'(V14 `figure_answer`, 11-08). 고치기 창 단추 설명 창, 그림 크기 단추(V13). 6단계 진행 중: 6-0(11-08) 메모리 실측 `output/mem-check/summary.md`, 공개 저장소 점검·코드 익명화(샘플 위치는 `samples/sample-book.properties`), 원장님 질문지 `docs/원장님 확인 질문지.md`(Word `output/docs/`). 원장님이 부탁한 일이 아니어서 다 만든 뒤 제안한다(질문지 답은 사용자 추정, 설계서 15장 7). 잠정 결정: 노트북이 서버(원장님이 들고 다님), 백업은 원장님 클라우드 동기화 폴더. 남은 것: 문서 공개 여부. 6-1(11-08): 고른 쪽만 묶어 Mathpix 전송, 삭제 재시도, 273쪽 조사 384MB에서 262MB(`output/mem-check/summary.md`), 사용 요금 기록·화면(V15 `api_cost`, `/costs`, `usage` 패키지, `RecordingLlmClient`, `LlmClient.needsKey()`). 6-2(11-08): 책 다시 분석(`POST /api/books/{id}/reanalyze`, 막는 조건 V16 `teacher_touched_at`·문제지·변형), 화면 줄바꿈(`preview/lineBreaks.ts`, Lua와 같은 규칙). 6-3(11-08): 설정 화면(학원 이름·월 한도 `AppSettings`·`MonthLimit`, 키 보기 보호, 연결 시험 `KeyCheck`, 형식 파일 올리기 `TemplateUploads`). Mathpix 서버 확인(11-08): 변환 내용은 이미 지워졌고 계정 목록에 기록(날짜·쪽 수)만 남음, API로 지울 수 없음. 다음 6-4, 시작 전 승인. 시험 AI 비용 누적 약 $0.40. 도구 호출 명령에서 역슬래시가 한 번 풀리므로 Java 글자에 역슬래시가 있는 수정은 편집 도구로 한다. 11-03 사용자 결정은 설계서 14장, 분석·실험 계획은 `docs/research/qanda-ta-analysis.md`. 이후 작업은 설계서 11장 5.5단계 표 순서로 시작 전 승인받는다. 한글 시험 파일은 `output/docx/20261103-hangul-test/`(개발 PC에는 한글이 없음). 비교 실험 1차는 11-03 완료(`output/compare-qanda/run1/summary.md`, 비용 0원). 개발 PC의 파이썬은 `py`로 부른다(PyMuPDF로 PDF 그림 확인 가능). 이어서 6단계를 진행한다. 6단계(배포와 운영) 계획 — 설치형 유지로 결정하고(11-03) 작업 목록을 설계서 11장 6-0~6-9로 다시 짰다. 작업마다 시작 전에 승인받는다. 먼저 원장님 확인(설계서 15장), 서버 PC 사양, 메모리 실측, v2 push 전 공개 저장소 점검(`origin`은 공개이고 main만 올라가 있음, 출판사 이름·실물 문구·샘플 출처 확인). 고칠 차이: Mathpix에 파일 전체를 올림(6-1), 모델 이름·단가 코드 고정(6-4), 키 조회 제한 없음(6-3). 개발 일지 `docs/devlog/2026-11-03-deploy-decision.md`. 5단계(변형 문제와 그림 틀)는 11-02 완료(사용자 Word 확인 "문제 없음"). `com.mathworksheet.variant`(VariantService 생성·독립 풀이(그림 포함) 검산·저장, VariantJobs 저장본 재사용·동시 처리), API `/api/compose/representatives|variants`, 화면 변형 포함·유형 변형 연습지·다른 변형으로 바꾸기, 그림 틀 8개(`figuretemplate`, Java2D), 회차 제목/유형 이름(V8, 필수 스타일 18개), 본문 줄바꿈(Lua 필터 규칙). 결정은 설계서 14장 "5단계" 표, 개발 일지 `docs/devlog/2026-11-02-v2-variants.md`, 확인 산출물 `output/stage5-check/`(make.mjs: 앱을 `--app.data-dir=…/output/stage3-run/data` 재생으로 띄운 뒤 실행), 시험 비용 약 $2.8. 4단계(시험지 만들기)는 11-01 완료: 고치기 팝업(`PUT /api/problems/{id}`, 원본 쪽 `GET /api/book-files/{id}/pages/{n}`), 고르기 규칙(`com.mathworksheet.compose`: `ProblemPicker` + `SelectionService`), 미리보기, Word 확장, 문제은행 거르기, 개발 일지 `docs/devlog/2026-11-01-v2-compose.md`. 역변환 비교 정규화는 설계서 14장 표의 규칙만(더할 때는 사용자 승인). 남은 과제: 문제집 샘플 시험(샘플 없음), 이미 등록한 책 다시 분석 기능(보기 나누기 등 새 규칙은 등록 때만 적용), 화면 미리보기의 본문 줄바꿈 규칙, 입체도형·색칠 그림 틀, 표준 단원 목록을 실제 교과서와 대조. 이전: 3단계(책 등록 흐름)는 10-29 완료(사용자 확인). `com.mathworksheet.book`(BookImportService·BookAnalyzer·BookAiStep·BookImportWorker, API `/api/books`), 화면 책·책 등록·설정 키. 샘플 3권 217문제 등록(리포트 `output/stage3-run/summary.md`). 개발용 재생: `--app.pdf.converter=replay --app.pdf.replay-dir=…/output/pdf-eval/cache`. 2단계(AI 품질 검증)는 10-29 완료(선생님 확인은 사용자 지시로 맞음 처리). 2단계는 `com.mathworksheet.ai`(LlmClient·Claude 구현·키 제공자·AiTasks·AnswerCompare) + `./gradlew aiTool` CLI, 리포트 `output/ai-eval/20261029-full/summary.md`(누적 LLM 비용 약 $1.9). 1단계는 10-27 완료(사용자 확인). 0단계 정리는 10-27 완료(태그 `v1-photo`에 사진 방식 보관). 1단계는 `com.mathworksheet.pdf`(inspect·convert·layout·split·answer·figure) + `./gradlew pdfTool` CLI로, DB·화면 없이 교과서 3곳 4파일을 쟀다(분리 97.3%, 정답지 답 찾음 100%, 최종 답 규칙 추출 73.7%, 본문 원문 대조 불일치 0, Mathpix 누적 148쪽, 리포트 `output/pdf-eval/20261027-225307/summary.md`). 라벨(`samples/labels-pdf/`)은 사람 확인 안 함. Mathpix 실제 단가는 PDF 쪽당 $0.005(10-27 확인). 문제집 샘플은 없이 진행한다(교과서와 같은 규칙). v2 데이터 모델(Flyway V5)은 3단계 시작 때 만들고 그때 v1 흔적(DB 테이블, Problem의 검수 상태·태그·휴지통, Mathpix v3/text·`OcrCli`·`ProblemSplitter`, 휴지통 화면)을 정리한다. 문제은행 화면의 원본 보기·본문 고치기·복제해서 변형 버튼은 4단계 문제 고치기 팝업과 함께 되살린다.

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
- LLM 모델·프롬프트 변경, AI 결과를 원본처럼(구분 없이) 저장하려는 경우. 예외: 배포 후 모델이 은퇴했을 때 프로그램이 같은 등급의 최신 모델로 자동 교체하는 것(기록을 남겨 화면에 알림, 설계서 10장)
- Mathpix·LLM 키·결제 문제, 분리·정답 매칭 정확도가 낮을 때
- 같은 실패가 3회 반복될 때

## 10. 금지 사항

- 원본 문제 본문 자동 정리·보정 코드(공백 정리, 오탈자 교정, 수식 "정규화" 저장 포함). 정규화는 역변환 **비교용**으로만 쓴다. Word 원고의 표시 보정은 절대 원칙 1의 두 가지만 허용하며 저장하지 않는다.
- 허용 용도(2장 2) 밖의 LLM 사용, LLM으로 원본 본문·보기·정답지 정답을 바꾸는 코드
- Mathpix·LLM API 외 외부 통신
- 코드에 출판사 이름으로 분기하는 것(출판사 설정으로 처리)
- API 키를 코드·로그·커밋에 남기는 것
- Mathpix 외부 이미지 링크 저장(mmd의 `cdn.mathpix.com` 링크는 지우고 그림은 PDF에서 직접 렌더링)
- `/samples`, `/output`, `application-local.yml` 커밋
- Flyway 없이 스키마 변경, 이미 적용된 마이그레이션 파일 수정
