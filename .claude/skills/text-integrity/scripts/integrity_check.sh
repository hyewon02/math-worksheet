#!/usr/bin/env bash
# 본문 불변 회귀 검사(CLAUDE.md 절대 원칙 1).
#  1) OCR 원문 → 나누기 → 본문·보기 구조화: 저장해 둔 실제 Mathpix 원문(output/ocr-eval/cache)으로
#     줄 글자 = 원문, 번호·보기 기호 말고는 글자가 바뀌지 않음을 확인한다(CachedSampleSweepTest). 원문이 없으면 건너뜀.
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

echo "== OCR 원문 → 나누기 → 구조화"
if ls "$ROOT"/output/ocr-eval/cache/*.json > /dev/null 2>&1; then
  (cd "$ROOT/backend" && ./gradlew -q test --tests "com.mathworksheet.split.CachedSampleSweepTest" -i) > "$OUT/ocr-split.log" 2>&1
  if [ $? -ne 0 ]; then
    echo "불일치: OCR 원문 → 본문 구간 (로그 $OUT/ocr-split.log)"
    status=1
  elif grep -q "SKIPPED" "$OUT/ocr-split.log"; then
    echo "건너뜀: 저장된 원문을 읽지 못함"
  else
    echo "일치: 저장된 원문 $(ls "$ROOT"/output/ocr-eval/cache/*.json | wc -l)장"
  fi
else
  echo "건너뜀: 저장된 원문 없음(output/ocr-eval/cache)"
fi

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
