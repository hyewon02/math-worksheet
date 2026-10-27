#!/usr/bin/env bash
# PDF 문제 나누기와 정확도: 앱과 같은 Java 코드(PdfProblemSplitter, SplitEval)를 CLI로 부른다. Mathpix를 부르지 않는다
# (저장된 변환 결과만 쓴다. 없는 쪽이 있으면 멈춤 → mathpix-pdf로 먼저 변환).
# 사용: split_eval.sh <PDF> <쪽 목록> <출력 폴더> [라벨.json] [구역설정.json]
# 결과: split.md(구역 표·문제 표), split.json, 라벨이 있으면 split-eval.md   종료 코드: 0 전부 맞음, 1 틀린 곳 있음, 2 오류
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
[ $# -ge 3 ] || { echo "사용: $0 <PDF> <쪽 목록> <출력 폴더> [라벨.json] [구역설정.json]"; exit 2; }
source "$ROOT/.claude/skills/docx-tool.sh"
mkdir -p "$3"
args=(split --pdf "$(abs_path "$1")" --pages "$2" --out "$(cd "$3" && (pwd -W 2>/dev/null || pwd))")
[ -n "${4:-}" ] && args+=(--labels "$(abs_path "$4")")
[ -n "${5:-}" ] && args+=(--rules "$(abs_path "$5")")
pdf_tool "${args[@]}"
