import { describe, expect, it } from 'vitest'
import { summarize } from './difficulty'

describe('난이도 정리', () => {
  it('하·중·상 개수와 띠 그래프 비율(합 100), 번호별 표를 만든다. 난이도가 없으면 중', () => {
    const s = summarize(['하', '하', null, '중', '상', '상'])
    expect(s.counts).toEqual({ 하: 2, 중: 2, 상: 2 })
    expect(s.percents.하 + s.percents.중 + s.percents.상).toBe(100)
    expect(s.rows[2]).toEqual({ number: 3, level: '중' })
  })

  it('문제가 없으면 모두 0', () => {
    expect(summarize([]).percents).toEqual({ 하: 0, 중: 0, 상: 0 })
  })
})
