/**
 * 검수 화면 강조(설계서 5장 4단계). 서버 ReviewMarks와 같은 규칙을 화면에서 다시 계산한다(선생님이 고칠 때마다 위치가 바뀌므로).
 * - 쪼개진 자모: 호환 자모(ㄱ U+3131 ~ ㅣ U+3163)가 이어진 구간에 모음(ㅏ U+314F ~)이 있으면. 자음만("ㄱㄴㄷ", 꼭짓점 이름)은 아님
 * - 첫가끝 자모(U+1100~11FF): 겉보기는 같지만 다른 문자 코드
 * - 신뢰도 낮은 줄: Mathpix 신뢰도 0.9 미만인 줄의 글자가 본문에 그대로 있으면 그 자리
 */

export type MarkKind = 'split-jamo' | 'conjoining-jamo' | 'low-confidence'

export interface Mark {
  from: number
  to: number
  kind: MarkKind
}

const isCompat = (c: number) => c >= 0x3131 && c <= 0x3163
const isVowel = (c: number) => c >= 0x314f && c <= 0x3163
const isConjoining = (c: number) => c >= 0x1100 && c <= 0x11ff

export function jamoMarks(text: string): Mark[] {
  const marks: Mark[] = []
  let i = 0
  while (i < text.length) {
    const c = text.charCodeAt(i)
    if (isCompat(c)) {
      let end = i
      let vowel = false
      while (end < text.length && isCompat(text.charCodeAt(end))) {
        vowel ||= isVowel(text.charCodeAt(end))
        end++
      }
      if (vowel) marks.push({ from: i, to: end, kind: 'split-jamo' })
      i = end
    } else if (isConjoining(c)) {
      let end = i
      while (end < text.length && isConjoining(text.charCodeAt(end))) end++
      marks.push({ from: i, to: end, kind: 'conjoining-jamo' })
      i = end
    } else {
      i++
    }
  }
  return marks
}

/** 신뢰도 낮은 줄의 글자가 본문에 남아 있는 곳. 선생님이 고쳐서 글자가 달라지면 더는 표시하지 않는다 */
export function lowConfidenceMarks(text: string, lines: string[]): Mark[] {
  const marks: Mark[] = []
  for (const line of lines) {
    const needle = line.trim()
    if (needle.length < 2) continue
    let at = text.indexOf(needle)
    while (at >= 0) {
      marks.push({ from: at, to: at + needle.length, kind: 'low-confidence' })
      at = text.indexOf(needle, at + needle.length)
    }
  }
  return marks
}

export const MARK_TITLES: Record<MarkKind, string> = {
  'split-jamo': '한글 자모가 쪼개져 있습니다(예: ㅇㅢ → 의)',
  'conjoining-jamo': '겉보기는 같지만 다른 문자입니다. 지우고 다시 입력해 주세요',
  'low-confidence': '글자를 읽은 확신이 낮은 줄입니다. 원본과 비교해 주세요',
}
