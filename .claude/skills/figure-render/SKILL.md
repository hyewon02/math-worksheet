---
name: figure-render
description: 나눈 문제의 그림을 PDF 원본에서 600dpi 회색조로 렌더링하고(난이도 점 지우기, 작은 아이콘 빼기, 색 그림 표시), 실제 크기로 인쇄해 볼 docx를 만든다. 그림 추출 규칙 변경, 새 출판사 샘플 확인 시 사용. Mathpix를 부르지 않는다.
---

# figure-render

```bash
bash .claude/skills/figure-render/scripts/render_figures.sh <PDF> <쪽 목록> <출력 폴더> [구역설정.json]
# 결과: png/*.png, figures.md, figures.json, print-check.docx   종료 코드: 0 정상, 2 오류
```

- 앱과 같은 Java 코드(`com.mathworksheet.pdf.figure.FigureRenderer`)를 `./gradlew pdfTool figures`로 부른다(설계서 9장).
- 좌표: Mathpix px × (렌더링 폭 / Mathpix 쪽 폭). PDFBox가 CropBox를 그리므로 재단 여백 보정은 하지 않는다.
- JPEG2000 사진이 든 PDF(실물: 출판사 B)는 `jai-imageio-jpeg2000`이 있어야 그려진다. 없으면 사진 자리가 빈칸이 되고 "Cannot read JPEG2000 image" 오류가 난다.
- 색이 많이 든 그림은 "색 그림: 흑백 인쇄 확인"으로 표시한다(설계서 9장 확인 필요 기준). 판정 기준 `COLORFUL_RATIO`는 1단계 측정으로 정한다.
- 인쇄 확인은 사람이 `print-check.docx`를 흑백으로 뽑아 본다.
