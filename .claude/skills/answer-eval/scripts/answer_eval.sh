#!/usr/bin/env bash
# 정답 매칭과 정확도: 앱과 같은 Java 코드(AnswerKeyParser, AnswerMatcher, FinalAnswer, AnswerEval)를 CLI로 부른다.
# Mathpix를 부르지 않는다(저장된 변환 결과만. 없는 쪽이 있으면 멈춤 → mathpix-pdf로 먼저 변환).
# 사용: answer_eval.sh <문제 PDF> <문제 쪽> <정답 PDF> <정답 쪽> <출력 폴더> [라벨.json] [구역설정.json]
# 결과: answers.md(문제별 짝·최종 답, 정답지에서 읽은 답), answers.json, 라벨이 있으면 answer-eval.md
# 종료 코드: 0 전부 맞음, 1 못 찾았거나 틀린 답 있음, 2 오류
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
[ $# -ge 5 ] || { echo "사용: $0 <문제 PDF> <문제 쪽> <정답 PDF> <정답 쪽> <출력 폴더> [라벨.json] [구역설정.json]"; exit 2; }
source "$ROOT/.claude/skills/docx-tool.sh"
mkdir -p "$5"
args=(answers --pdf "$(abs_path "$1")" --pages "$2" --answer-pdf "$(abs_path "$3")" --answer-pages "$4"
      --out "$(cd "$5" && (pwd -W 2>/dev/null || pwd))")
[ -n "${6:-}" ] && args+=(--labels "$(abs_path "$6")")
[ -n "${7:-}" ] && args+=(--rules "$(abs_path "$7")")
pdf_tool "${args[@]}"
