import { describe, expect, it } from 'vitest'
import { groupTypes, isWorking, needsTeacher, rangeText, splitSections } from './books'
import type { SectionView, TypeView } from './books'

const section = (id: number, problemCount: number): SectionView => ({
  id,
  name: `구역${id}`,
  kind: problemCount > 0 ? 'EXERCISE' : 'ACTIVITY',
  included: problemCount > 0,
  problemCount,
  example: null,
})

describe('책 등록 도우미', () => {
  it('구역 표는 문제가 나온 구역과 빼는 구역으로 나눈다', () => {
    const r = splitSections([section(1, 0), section(2, 7), section(3, 0)])
    expect(r.withProblems.map((s) => s.id)).toEqual([2])
    expect(r.excluded.map((s) => s.id)).toEqual([1, 3])
  })

  it('쪽 범위에 인쇄 쪽 번호가 있으면 함께 보여 준다', () => {
    expect(rangeText({ bookFileId: 1, kind: 'PROBLEM', fromPage: 1, toPage: 54, printedFrom: 186, printedTo: 277 })).toBe(
      '1~54쪽(인쇄 186~277쪽)',
    )
    expect(rangeText({ bookFileId: 1, kind: 'ANSWER', fromPage: 22, toPage: 27, printedFrom: null, printedTo: null })).toBe('22~27쪽')
  })

  it('유형은 소단원별로 묶는다', () => {
    const t = (id: number, unit: string): TypeView => ({
      id, standardUnitId: 1, standardUnit: unit, name: `유형${id}`, description: null, representative: true, confirmed: false, problems: 0,
    })
    expect(groupTypes([t(1, '다각형'), t(2, '원과 부채꼴'), t(3, '다각형')]).map((g) => [g.unit, g.types.length])).toEqual([
      ['다각형', 2],
      ['원과 부채꼴', 1],
    ])
  })

  it('변환·분석 중에는 다시 읽고, 확인 단계는 선생님 차례로 본다', () => {
    expect(isWorking('CONVERT')).toBe(true)
    expect(isWorking('UNIT_CHECK')).toBe(false)
    expect(needsTeacher('SECTION_CHECK')).toBe(true)
    expect(needsTeacher('DONE')).toBe(false)
  })
})
