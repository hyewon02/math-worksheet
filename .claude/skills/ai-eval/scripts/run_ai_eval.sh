#!/usr/bin/env bash
# 2단계 AI 품질 측정: 앱과 같은 Java 코드(com.mathworksheet.ai)를 CLI로 부른다. LLM API를 부르므로 비용이 든다.
# 실행 전 사용자에게 호출 수·예상 비용 승인을 받는다(CLAUDE.md 9장). 같은 요청은 저장본(output/ai-eval/cache)을 쓴다.
# 사용: run_ai_eval.sh <출력 폴더> [--limit N] [--max-calls 600] [--max-dollars 10] [--classify 60] [--variants 30] [--replay]
# 결과: summary.md, review-types.md, review-variants.md, results.json   종료 코드: 0 끝까지, 1 상한에서 멈춤, 2 오류
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
[ $# -ge 1 ] || { echo "사용: $0 <출력 폴더> [옵션…]"; exit 2; }
source "$ROOT/.claude/skills/docx-tool.sh"
out="$1"; shift
mkdir -p "$out"
ai_tool eval --sets-file "$(abs_path "$ROOT/.claude/skills/ai-eval/sets.txt")" \
  --results "$(abs_path "$ROOT/output/pdf-eval/dev-full")" --labels "$(abs_path "$ROOT/samples/labels-pdf")" \
  --cache "$(abs_path "$ROOT/output/ai-eval/cache")" --out "$(cd "$out" && (pwd -W 2>/dev/null || pwd))" "$@"
