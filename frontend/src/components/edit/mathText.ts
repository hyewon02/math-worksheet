/**
 * 수식 고치기 도우미(11-07 비교 2차 사용자 의견 1·7번: 분수로 고치기가 어렵고 정답 칸에 LaTeX가 그대로 보임).
 * 화면에서 고칠 때만 쓴다. 저장 본문을 자동으로 바꾸지 않는다(선생님이 적용을 눌러야 바뀜).
 */

const SYMBOLS: [string, string][] = [
  ['°', String.raw`^{\circ}`],
  ['×', String.raw`\times `],
  ['÷', String.raw`\div `],
  ['□', String.raw`\square `],
  ['π', String.raw`\pi `],
  ['∠', String.raw`\angle `],
  ['△', String.raw`\triangle `],
  ['≤', String.raw`\le `],
  ['≥', String.raw`\ge `],
]

/** 마우스로 고른 글을 수식 창의 처음 값으로: 안의 수식 표시는 풀고, 기호는 수식 명령으로, 한글은 글자 그대로(\text) */
export function textToTex(text: string): string {
  let t = text.replace(/\\\(|\\\)/g, '').trim()
  for (const [from, to] of SYMBOLS) t = t.split(from).join(to)
  t = t.replace(/[가-힣]+(?:\s+[가-힣]+)*/g, (m) => String.raw`\text{${m}}`)
  return t.replace(/\s+/g, ' ').trim()
}

/** 정답 칸 보여 주기: 수식 표시 없이 LaTeX 명령만 있는 답(정답지 원문)은 통째로 수식으로 그린다 */
export function answerForDisplay(answer: string): string {
  if (!answer.trim()) return ''
  if (answer.includes('\\(') || !/\\[a-zA-Z]/.test(answer)) return answer
  return `\\(${answer.trim()}\\)`
}
