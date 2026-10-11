import { describe, expect, it } from 'vitest'
import { columnCount, findTables, replaceTable } from './tables'

const t3 = '\\begin{tabular}[t]{|l|l|l|}\n\\hline a & b & c \\\\\n\\end{tabular}'

describe('본문의 LaTeX 표', () => {
  it('열 지정에서 열 수를 센다', () => {
    expect(columnCount(t3)).toBe(3)
    expect(columnCount('\\begin{tabular}{|c|p{2cm}|r|}x\\end{tabular}')).toBe(3)
  })

  it('표 제목이 있는 표와 단락 속 표를 모두 찾는다', () => {
    const body = `앞 글\n${t3}\n중간\n\\begin{table}\n\\caption{제목}\n${t3}\n\\end{table}`
    const tables = findTables(body)
    expect(tables).toHaveLength(2)
    expect(body.slice(tables[1].start, tables[1].end)).toContain('\\caption{제목}')
  })

  it('고른 표만 그림 표시로 바꾸고 나머지 글자는 그대로 둔다', () => {
    const body = `앞 글\n${t3}\n뒤 글`
    expect(replaceTable(body, 0, '[그림:p1_1]')).toBe('앞 글\n[그림:p1_1]\n뒤 글')
    expect(replaceTable(body, 3, 'x')).toBe(body)
  })
})
