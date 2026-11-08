/**
 * 본문 줄바꿈 규칙(6-2): Word의 Lua 필터(worksheet/filters/worksheet.lua keep_line_break)와 같은 규칙으로
 * 화면 미리보기에서도 살릴 줄바꿈만 살린다. 둘 중 하나를 바꾸면 다른 쪽도 같이 바꾼다(docs/manuscript-format.md "본문 줄바꿈").
 *   - 다음 줄이 항목으로 시작: (1) 1) ⑴ ① ㄱ. 가. (가) - · • ※ (단, (단위
 *   - 이 줄이 문장 부호로 끝남(. ? ! :), 온통 괄호인 줄, 짧은 이름 줄(공백 뺀 4글자 이하, 한글 있음, 수식 없음)
 *   - 두 줄 모두 한글이 없음(자료 숫자 목록)
 */

/** 줄 글자에서 수식 자리(Lua MATH_MARK와 같음) */
export const MATH_MARK = '\u0001'
const SHORT_LABEL_MAX = 4
const ITEM_SYLLABLES = new Set([...'가나다라마바사아자차카타파하'])

/** 원문 한 줄 → 규칙을 볼 글자: 수식은 표시 하나로, 그림 표시는 빼고 앞뒤 공백은 지운다 */
export function lineText(line: string): string {
  return line
    .replace(/\\\((.*?)\\\)/gs, MATH_MARK)
    .replace(/\[그림:[^\]]+\]/g, '')
    .replace(/\\([<>*_[\]#%&$])/g, '$1')
    .trim()
}

export function hasHangul(s: string): boolean {
  return /[가-힣ᄀ-ᇿㄱ-ㆎ]/.test(s)
}

/** 하위 문항·항목 표시로 시작하는가. "(1)에서 구한 값"처럼 번호 뒤에 글자가 바로 붙으면 항목이 아니다 */
export function startsItem(s: string): boolean {
  const num = /^\(\d+\)(.*)$/s.exec(s) ?? /^\d+\)(.*)$/s.exec(s)
  if (num) {
    const rest = num[1]
    if (rest === '' || rest[0] === ' ' || rest[0] === MATH_MARK) return true
  }
  if (/^- /.test(s) || /^\(단[ ,:]/.test(s) || /^\(단위/.test(s)) return true
  const chars = [...s]
  const paren = chars[0] === '('
  const c = chars[paren ? 1 : 0]
  if (c === undefined) return false
  const after = chars.slice(paren ? 2 : 1).join('')
  if (paren) return ITEM_SYLLABLES.has(c) && after[0] === ')'
  const cp = c.codePointAt(0)!
  if ((cp >= 0x2474 && cp <= 0x2487) || (cp >= 0x2460 && cp <= 0x2473)) return true // ⑴ ①
  if (cp === 0x203b) return true // ※
  if ((cp === 0xb7 || cp === 0x2022) && after[0] === ' ') return true // · •
  if (((cp >= 0x3131 && cp <= 0x314e) || (cp >= 0x1100 && cp <= 0x1112)) && after[0] === '.') return true // ㄱ.
  return ITEM_SYLLABLES.has(c) && after.startsWith('. ') // 가.
}

function isShortLabel(s: string): boolean {
  if (s.includes(MATH_MARK) || !hasHangul(s)) return false
  return [...s.replace(/\s/g, '')].length <= SHORT_LABEL_MAX
}

/** 이 두 줄(원문) 사이의 줄바꿈을 살릴지 */
export function keepLineBreak(line: string, next: string): boolean {
  const a = lineText(line)
  const c = lineText(next)
  if (startsItem(c)) return true
  if (/[.?!:]$/.test(a) || /^\(.*\)$/s.test(a) || isShortLabel(a)) return true
  return !hasHangul(a) && !hasHangul(c)
}

/** 그림 표시만 있는 줄(따로 한 줄로 놓는다) */
export function isFigureLine(line: string): boolean {
  return /^\s*(\[그림:[^\]]+\]\s*)+$/.test(line)
}
