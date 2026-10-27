#!/usr/bin/env bash
# 본문 불변 회귀 검사(CLAUDE.md 절대 원칙 1).
#  1) PDF 변환 원문 → 나누기: 저장해 둔 실제 Mathpix PDF 변환(output/pdf-eval/cache)으로 나눈 본문 줄이
#     원문 줄 글자의 연속된 일부인지 확인한다(BodyIntegrity). 원문·샘플이 없으면 건너뜀.
#  2) 문제은행 → 원고 조립: ManuscriptGoldenTest(build-test에 포함)
#  3) 원고 → docx → 역변환: 샘플 원고마다 학생용·정답지를 만들고 문제 본문을 글자 단위로 비교한다.
#
# 사용: bash .claude/skills/text-integrity/scripts/integrity_check.sh [형식.docx]
# 출력: /output/integrity/{실행ID}/  종료 코드: 0 전체 일치, 1 불일치, 2 실행 오류
set -u
ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
TEMPLATE="${1:-$ROOT/worksheet/templates/naesin-2col.docx}"
RUN_ID="$(date +%Y%m%d-%H%M%S)"
OUT="$ROOT/output/integrity/$RUN_ID"
mkdir -p "$OUT"

status=0

echo "== PDF 변환 원문 → 나누기"
# 라벨 파일(samples/labels-pdf/*.json)의 "file"마다, 저장된 Mathpix 변환 쪽 전부(--pages cached)로 나누고
# 본문 줄이 원문 줄 글자의 연속된 일부인지 본다(BodyIntegrity). Mathpix를 부르지 않는다.
source "$ROOT/.claude/skills/docx-tool.sh"
checked=0
for label in "$ROOT"/samples/labels-pdf/*.json; do
  [ -f "$label" ] || continue
  file="$(node -e "console.log(JSON.parse(require('fs').readFileSync(0, 'utf8')).file)" < "$label")"
  pdf="$ROOT/samples/pdf/$file"
  [ -f "$pdf" ] || pdf="$(find "$ROOT/samples/pdf" -path "*/$file" | head -1)"
  [ -n "$pdf" ] && [ -f "$pdf" ] || { echo "건너뜀: PDF 없음 ($file)"; continue; }
  name="$(basename "$label" .json)"
  mkdir -p "$OUT/pdf-$name"
  pdf_tool split --pdf "$(abs_path "$pdf")" --pages cached --out "$(cd "$OUT/pdf-$name" && (pwd -W 2>/dev/null || pwd))" > "$OUT/pdf-$name.log" 2>&1
  line="$(grep '본문 원문 대조' "$OUT/pdf-$name.log")"
  if [ -z "$line" ]; then
    echo "실행 오류: $name (로그 $OUT/pdf-$name.log)"; status=2
  elif echo "$line" | grep -q '불일치 0$'; then
    echo "일치: $name — $line"; checked=$((checked + 1))
  else
    echo "불일치: $name — $line (로그 $OUT/pdf-$name.log)"; status=1
  fi
done
[ $checked -eq 0 ] && echo "건너뜀: 저장된 PDF 변환 원문 또는 라벨 없음"

for md in "$ROOT"/worksheet/samples/*.md; do
  name="$(basename "$md" .md)"
  bash "$ROOT/.claude/skills/docx-build/scripts/build_docx.sh" "$md" "$OUT" "$TEMPLATE" > "$OUT/$name-build.log" 2>&1 || { echo "생성 실패: $name"; status=2; continue; }
  for kind in student answers; do
    echo "== $name ($kind)"
    bash "$ROOT/.claude/skills/roundtrip-verify/scripts/roundtrip.sh" "$md" "$OUT/$name-$kind.docx" "$OUT/$name-$kind-verify.json"
    code=$?
    [ $code -gt $status ] && status=$code
  done
done
echo "결과: $OUT (종료 코드 $status)"
exit $status
