/**
 * 본문의 LaTeX 표(설계서 9장: OCR이 준 그대로 저장)를 찾고 열 수를 센다.
 * - "표를 그림으로": 선생님이 고른 표 글자를 그림 표시로 바꿀 때 위치를 찾는다
 * - 열이 많은 표 경고: 2단 문제지의 한 단(약 8.2cm)에 들어가지 않을 표
 */

/** 2단 형식 한 단에 무리 없이 들어가는 열 수. 이보다 많으면 경고 */
export const MAX_TABLE_COLUMNS = 7

export interface LatexTable {
  start: number
  end: number
  columns: number
}

const TABLE = /\\begin\{(table|tabular)\}[\s\S]*?\\end\{\1\}/g

export function findTables(text: string): LatexTable[] {
  const out: LatexTable[] = []
  for (const m of text.matchAll(TABLE)) {
    out.push({ start: m.index!, end: m.index! + m[0].length, columns: columnCount(m[0]) })
  }
  return out
}

/** \begin{tabular}[t]{|l|l|c|} 의 열 지정에서 l·c·r·p{…} 개수 */
export function columnCount(table: string): number {
  const begin = /\\begin\{tabular\}(?:\[[^\]]*\])?\{/.exec(table)
  if (!begin) return 0
  // 열 지정은 중괄호가 겹칠 수 있다(p{2cm}): 짝이 맞는 닫는 중괄호까지
  let depth = 1
  let k = begin.index + begin[0].length
  const from = k
  for (; k < table.length && depth > 0; k++) {
    if (table[k] === '{') depth++
    else if (table[k] === '}') depth--
  }
  const spec = table.slice(from, k - 1).replace(/\{[^}]*\}/g, '')
  return (spec.match(/[lcrpmbX]/g) ?? []).length
}

/** n번째(0부터) 표 글자를 바꾼다 */
export function replaceTable(text: string, index: number, replacement: string): string {
  const t = findTables(text)[index]
  if (!t) return text
  return text.slice(0, t.start) + replacement + text.slice(t.end)
}
