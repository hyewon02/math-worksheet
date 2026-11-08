---
name: pdf-inspect
description: PDF를 비용 없이 조사한다(쪽 수, 책갈피, 쪽 레이블, 글자 층 품질, 쪽마다 인쇄 쪽 번호). 새 샘플·새 출판사를 받았을 때, 쪽 번호·글자 층 규칙을 바꾼 뒤 사용. Mathpix를 부르지 않는다.
---

# pdf-inspect

```bash
bash .claude/skills/pdf-inspect/scripts/inspect.sh <PDF 파일|폴더> [출력 폴더]
# 출력: output/pdf-eval/{실행ID}/inspect.md, inspect.json   종료 코드: 0 정상, 2 실행 오류
```

- 앱과 같은 Java 코드(`com.mathworksheet.pdf.inspect.PdfInspector`)를 `./gradlew pdfTool inspect`로 부른다(설계서 16장).
- 인쇄 쪽 번호 출처: 쪽 레이블(실제 번호일 때) → 글자 층 꼬리말 → Mathpix `page_info`(변환한 쪽) → 앞뒤 추정. 출처가 표의 "출처" 칸에 나온다.
- 글자 층 품질: 한글 음절 비율이 `PdfInspector.BROKEN_HANGUL_RATIO`(0.6) 미만이면 BROKEN. 깨진 책은 등록 때 "먼저 변환" 흐름으로 간다(설계서 5장 A-1).
- 글자 층 글자는 구조 단서·대조용이다. 본문으로 쓰지 않는다(CLAUDE.md 절대 원칙 1).
- 주의: xpdf `pdftotext`는 한국어 글꼴 대응표가 없어 일부 PDF(출판사 A)의 한글을 깨뜨린다. 판단은 이 스킬(PDFBox) 결과로 한다.
