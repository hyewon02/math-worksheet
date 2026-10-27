#!/usr/bin/env bash
# PDF 무료 조사: 앱과 같은 Java 로직(PdfInspector)을 CLI로 부른다. Mathpix를 부르지 않는다.
# 사용: inspect.sh <PDF 파일|폴더> [출력 폴더]   기본 출력: output/pdf-eval/{실행ID}/
# 결과: inspect.md(쪽별 표), inspect.json   종료 코드: 0 정상, 2 실행 오류
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
[ $# -ge 1 ] || { echo "사용: $0 <PDF 파일|폴더> [출력 폴더]"; exit 2; }
source "$ROOT/.claude/skills/docx-tool.sh"
OUT="${2:-$ROOT/output/pdf-eval/$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUT"
if [ -d "$1" ]; then IN="$(cd "$1" && (pwd -W 2>/dev/null || pwd))"; else IN="$(abs_path "$1")"; fi
pdf_tool inspect --pdf "$IN" --out "$(cd "$OUT" && (pwd -W 2>/dev/null || pwd))"
