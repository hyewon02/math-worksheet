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
- 구간 1 OCR 원문 → 나누기 → 구조화: 저장된 실제 Mathpix 원문(`output/ocr-eval/cache`, git 제외)으로 `CachedSampleSweepTest`를 돌린다. 줄 글자를 이어 붙이면 원문과 같고, 번호 경계로 나눈 구간을 구조화해도(보기·<보기> 떼기) 글자가 바뀌지 않아야 한다. 원문이 없으면 건너뛴다. v2 1단계에서 PDF 변환 원문(`output/pdf-eval/cache`)으로 바꾼다.
- 구간 2 문제은행(DB) → 스냅샷 → 원고 조립: `ManuscriptGoldenTest`(build-test에 포함)가 `sample-01.md`와 글자 단위로 비교한다.
- 구간 3 원고 → docx → 역변환: `worksheet/samples/*.md` 전부를 학생용·정답지로 만들고(docx-build) 역변환 비교(roundtrip-verify)한다.
