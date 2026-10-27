#!/usr/bin/env bash
# Mathpix PDF 변환: 앱과 같은 Java 코드(MathpixPdfConverter + PdfPageCache)를 CLI로 부른다.
# 사용: convert.sh <PDF> <쪽 목록 예: 5,11,19-20> <새로 변환할 최대 쪽 수>
#       convert.sh <PDF> <쪽 목록> --replay        저장본만 쓴다(호출 없음)
# 저장: output/pdf-eval/cache/{파일해시16}/p{쪽}.json   종료 코드: 0 정상, 2 오류
# 비용이 드는 실행이다. 실행 전 쪽 수와 예상 비용을 사용자에게 확인받는다(CLAUDE.md 9장).
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
[ $# -eq 3 ] || { echo "사용: $0 <PDF> <쪽 목록> <최대 쪽 수 | --replay>"; exit 2; }
source "$ROOT/.claude/skills/docx-tool.sh"
if [ "$3" = "--replay" ]; then
  pdf_tool convert --pdf "$(abs_path "$1")" --pages "$2" --replay
else
  pdf_tool convert --pdf "$(abs_path "$1")" --pages "$2" --max "$3"
fi
