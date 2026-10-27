---
name: text-integrity
description: 샘플 원문 → 저장 → 원고 → docx → 역변환까지 본문 글자가 바뀌지 않았는지 검사한다. 본문 저장·조립·변환 경로의 코드 변경 시 사용.
---

# text-integrity

```bash
bash .claude/skills/text-integrity/scripts/integrity_check.sh [형식.docx]
# 출력: output/integrity/{실행ID}/  종료 코드: 0 전체 일치, 1 불일치, 2 실행 오류
```

- 본문 불변 원칙(CLAUDE.md 절대 원칙 1)의 회귀 검사다. 실패하면 원인 코드를 고치고, 기대값은 바꾸지 않는다.
- 구간 1 PDF 변환 원문 → 나누기: 라벨 파일(`samples/labels-pdf/*.json`)의 PDF마다 저장된 Mathpix 변환 쪽 전부(`pdf_tool split --pages cached`, 호출 없음)로 나누고, 본문 줄(그림 표시 제외)의 공백 뺀 글자가 원문 줄 글자를 이은 것의 연속된 일부인지 본다(`BodyIntegrity`). 원문·샘플이 없으면 건너뛴다.
- 구간 2 문제은행(DB) → 스냅샷 → 원고 조립: `ManuscriptGoldenTest`(build-test에 포함)가 `sample-01.md`와 글자 단위로 비교한다.
- 구간 3 원고 → docx → 역변환: `worksheet/samples/*.md` 전부를 학생용·정답지로 만들고(docx-build) 역변환 비교(roundtrip-verify)한다.
