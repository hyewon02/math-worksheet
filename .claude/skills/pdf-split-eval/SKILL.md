---
name: pdf-split-eval
description: 저장된 Mathpix PDF 변환 결과로 문제를 자동으로 나누고(구역 표·문제 표), 라벨이 있으면 분리 정확도를 계산한다. v2 1단계, 분리 규칙·구역 규칙(SectionRules) 변경 후 사용. Mathpix를 부르지 않는다.
---

# pdf-split-eval

```bash
bash .claude/skills/pdf-split-eval/scripts/split_eval.sh <PDF> <쪽 목록> <출력 폴더> [라벨.json] [구역설정.json]
# 결과: split.md, split.json, (라벨 있으면) split-eval.md·json   종료 코드: 0 전부 맞음, 1 틀린 곳 있음, 2 오류
```

- 앱과 같은 Java 코드(`com.mathworksheet.pdf.split.PdfProblemSplitter`, `SplitEval`)를 `./gradlew pdfTool split`으로 부른다.
- 저장된 변환 결과(`output/pdf-eval/cache`)만 쓴다. 없는 쪽이 있으면 멈추므로 먼저 mathpix-pdf로 변환한다(비용·승인).
- 구역 설정(선택): `{"구역 이름": true|false}` — 선생님이 구역 표에서 고르는 값을 흉내 낸다. 없으면 기본 규칙만 쓴다(배포 후와 같은 조건).
- 라벨: `samples/labels-pdf/{출판사}_{파일}.json`(git 제외). 형식은 `SplitEval`(file, checked, problems[page, section, number, start, note]). `checked=false`면 리포트에 "사람 확인 안 함"이 붙는다. 틀린 라벨이 확인되면 JSON을 고치고 다시 잰다.
- 라벨을 결과에 맞춰 바꾸지 않는다(CLAUDE.md 9장). 결과가 틀렸으면 규칙을 고친다.
- 맞음 기준: 같은 구역(공백 무시)·번호·시작 쪽 + 본문이 라벨 첫머리로 시작.
