#!/usr/bin/env bash
# 문제 그림 렌더링: 앱과 같은 Java 코드(FigureRenderer)를 CLI로 부르고, 실제 크기 인쇄 확인용 docx를 만든다.
# Mathpix를 부르지 않는다(저장된 변환 결과만).
# 사용: render_figures.sh <PDF> <쪽 목록> <출력 폴더> [구역설정.json]
# 결과: png/*.png(600dpi 회색조), figures.md, figures.json, print-check.docx   종료 코드: 0 정상, 2 오류
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
[ $# -ge 3 ] || { echo "사용: $0 <PDF> <쪽 목록> <출력 폴더> [구역설정.json]"; exit 2; }
source "$ROOT/.claude/skills/docx-tool.sh"
mkdir -p "$3"
OUT="$(cd "$3" && (pwd -W 2>/dev/null || pwd))"
args=(figures --pdf "$(abs_path "$1")" --pages "$2" --out "$OUT")
[ -n "${4:-}" ] && args+=(--rules "$(abs_path "$4")")
pdf_tool "${args[@]}" || exit $?
(cd "$3" && pandoc figures.md -o print-check.docx) && echo "인쇄 확인용: $3/print-check.docx"
