# 수학 시험지 자동 생성 프로그램

학원 선생님이 출판사 디지털 PDF(교과서·문제집과 정답지)를 등록해 두면, **기준 교과서의 시험 범위에서 문제를 자동으로 뽑아 Word 시험지와 답지**를 만들어 주는 사내용 웹 프로그램입니다. 대상은 중학교(중1~중3) 내신입니다. 학원 PC 한 대에 설치해 서버로 쓰고, 다른 선생님은 같은 네트워크에서 브라우저로 접속합니다.

> 2026-10-27 기획 전환: 사진 촬영 + 사람 전수 검수 방식(v1)에서 PDF 자동 생성 방식(v2)으로 바꿨습니다. 설계서 v2와 실물 PDF 조사를 마쳤고, v2 구현을 시작하기 전 정리 단계입니다. Word 생성·검증 파이프라인과 문제은행·시험지 API는 v1에서 만든 것을 이어서 씁니다.

## 흐름

1. **책 등록**(책마다 한 번): PDF 글자 층과 쪽 레이블로 쪽 번호·단원·구역을 무료로 추천 → 선생님이 단원 표·구역 표 확인 → Mathpix PDF 변환(필요한 쪽만) → 문제 자동 분리, 그림 600dpi 추출, 정답지에서 "구역 + 쪽 범위 + 번호"로 정답 매칭 → 난이도(책 표시 우선)·유형 분류와 해설 요약
2. **시험지 만들기**(매번): 기준 교과서·시험 범위·옵션 선택 → 대표 유형 포함 자동 선택(+AI 변형 문제) → 미리보기에서 "확인 필요" 문제만 확인 → Word 시험지·답지

## 핵심 원칙

- **원본 본문 불변**: 원본 문제의 본문·보기는 Mathpix 변환 결과 그대로 둡니다. 코드도 AI도 "자연스럽게" 고쳐 쓰지 않습니다.
- **AI는 정해진 용도로만**: 난이도·유형 분류, 해설 요약, 채점 기준, 변형 문제, 독립 풀이 검산, 정답 찾기 보조(원문 인용)에만 씁니다. AI가 새로 쓴 것은 원본과 구분해 표시합니다.
- **전수 검수 없음**: 프로그램이 의심스러운 문제에 "확인 필요"를 붙이고, 선생님은 그 문제만 확인합니다.
- **출판사 차이는 설정으로**: 코드에 출판사별 분기를 넣지 않고, 등록 때 선생님이 확인한 구역 표가 출판사 설정으로 쌓입니다.
- **서버 비용 0원**: 설치 파일 하나(JRE·Pandoc 포함)로 학원 PC에서 돌아갑니다. 외부 통신은 Mathpix와 LLM API뿐입니다.

## 기술 스택

| 영역 | 사용 기술 |
| --- | --- |
| 백엔드 | Java 21, Spring Boot 3.5, Spring Data JPA, Flyway |
| DB | H2 (파일 모드) |
| 프론트엔드 | React 19, Vite, TypeScript, KaTeX, MathLive, CodeMirror 6 |
| 문서 생성 | Pandoc + reference.docx + Lua 필터, Apache POI |
| PDF | Apache PDFBox(글자 층·쪽 레이블·그림 렌더링), Mathpix API v3/pdf |
| AI | LLM API(구조화 출력) |
| CI | GitHub Actions (Windows) |

## 구조

```
backend/     Spring Boot (Gradle). 패키지는 기능별(pdf, book, problem, worksheet …)
frontend/    React + Vite. 빌드 결과가 backend의 static 폴더로 들어가 한 프로그램으로 배포
worksheet/   Word 형식 파일·Lua 필터·샘플 원고 (Gradle이 리소스로 복사)
docs/        설계서(design.md v2, archive/design-v1.md), 원고 형식, 개발 일지(devlog/)
```

## 실행

```bash
cd backend && ./gradlew test       # 테스트 (Java 21은 Gradle 툴체인이 자동으로 받음)
cd backend && ./gradlew bootRun    # http://localhost:8080

cd frontend && npm install
cd frontend && npm run dev         # http://localhost:5173 (/api는 8080으로 프록시)
cd frontend && npm run build       # backend static 폴더로 출력
```

- 샘플 문제 12개가 든 상태로 실행: `cd backend && ./gradlew bootRun --args='--spring.profiles.active=dev'`
- 필요 도구: Node 22.14 이상(개발·CI는 24), Pandoc 3.x
- Mathpix 키: `backend/application-local.yml.example`을 `application-local.yml`로 복사하거나 환경 변수 `MATHPIX_APP_ID`, `MATHPIX_APP_KEY`

## API (v1에서 이어 쓰는 것)

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| GET | `/api/problems?textbook=&grade=&type=&q=&page=&size=` | 문제은행 검색. `q`는 띄어쓰기·LaTeX 명령어 무시 |
| GET | `/api/problems/{id}` | 문제 하나(보기·그림·묶음 포함) |
| PATCH | `/api/problems/{id}/answer` | 정답 수정. `version`이 다르면 409 |
| POST | `/api/problems/{id}/variant` | 복제해서 직접 변형 |
| POST / PATCH / DELETE | `/api/problems/{id}/figures[/{marker}]` | 그림 올리기 / 크기 / 빼기(`version` 확인) |
| GET | `/api/figures/{marker}` | 그림 |
| GET | `/api/templates` | 시험지 형식 목록 |
| GET / POST | `/api/worksheets` | 저장된 시험지 목록 / 새 시험지(문제 내용을 스냅샷으로 복사) |
| GET / PUT | `/api/worksheets/{id}` | 시험지 / 순서·풀이 공간·제목 수정(`version` 확인) |
| POST | `/api/worksheets/{id}/refresh` | 문제은행에서 수정된 문제를 최신으로 갱신 |
| POST | `/api/worksheets/{id}/duplicate` | 복제 |
| POST | `/api/worksheets/{id}/generate` | 원고 조립 → Word 변환 → 빈칸 채우기 → 역변환 비교. 결과와 내려받기 토큰 |
| GET | `/api/downloads/{token}/{student\|answers\|both}` | 시험지 / 답지 / 둘 다(zip) |

책 등록, 시험지 자동 선택, 바꾸기 API는 v2에서 추가합니다(설계서 13장).

## 문서

- [설계서 v2](docs/design.md): 요구사항, 처리 흐름, 데이터 모델, 화면, 로드맵, 설계 결정 기록, 구현 스펙
- [설계서 v1](docs/archive/design-v1.md): 사진·검수 방식(Word 생성·운영 세부는 여기를 따름)
- [원고 형식](docs/manuscript-format.md)
- [개발 일지](docs/devlog/README.md): 단계별로 한 일, 결정과 이유, 겪은 문제
