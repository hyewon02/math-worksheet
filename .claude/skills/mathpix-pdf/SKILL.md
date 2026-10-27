---
name: mathpix-pdf
description: PDF의 지정한 쪽을 Mathpix v3/pdf로 변환해 쪽별 원문(lines.json)을 캐시에 저장한다. 캐시에 있는 쪽은 다시 부르지 않는다. v2 1단계, Mathpix PDF 연동 코드 작성·디버깅, 새 샘플 측정 시 사용. 비용이 드는 실행이라 사용자 승인이 필요하다.
---

# mathpix-pdf

```bash
bash .claude/skills/mathpix-pdf/scripts/convert.sh <PDF> <쪽 목록> <새로 변환할 최대 쪽 수>
bash .claude/skills/mathpix-pdf/scripts/convert.sh <PDF> <쪽 목록> --replay   # 저장본만, 호출 없음
# 저장: output/pdf-eval/cache/{파일해시16}/p{쪽}.json, runs/{시각}_p{범위}/status.json·result.mmd
```

- 앱과 같은 Java 코드(`com.mathworksheet.pdf.convert.MathpixPdfConverter`, `PdfPageCache`)를 `./gradlew pdfTool convert`로 부른다.
- **실행 전 사용자 승인**: 새로 변환할 쪽 수와 예상 비용(설계 가정 쪽당 $0.005, 실제 단가 확인 필요)을 알리고 승인받는다. 최대 쪽 수를 넘으면 부르지 않고 멈춘다.
- 키는 `backend/application-local.yml`(또는 설정 화면·환경 변수)에서 `MathpixCredentialsProvider`로 읽고 `••••1234`로만 보인다.
- 옵션: `page_ranges`, `\( \)`·`\[ \]` 수식 구분, `rm_spaces`, `improve_mathpix=false`. 결과를 받은 뒤 Mathpix 서버 사본을 지운다.
- 원문은 고치지 않는다. `result.mmd`의 `cdn.mathpix.com` 그림 링크는 참고용 캐시에만 있고 앱 데이터로 옮기지 않는다.
- 실험 도구(E1)가 남긴 옛 캐시(`{해시16}_p{범위}/lines.json`)도 자동으로 쪽 단위로 옮겨 쓴다.
