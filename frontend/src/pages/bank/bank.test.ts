import { describe, expect, it } from 'vitest'
import type { ProblemView } from '../../api/types'
import { contains, emptyDraft } from '../compose/draft'
import { addSelected, allSelected, nextSubMarker, toggleAll, toggleChip, toggleSelected } from './bank'

const problem = (id: number) =>
  ({ id, textbook: '책', page: 10, originalNumber: String(id), bodyMarkdown: '본문', group: null, choices: [], figures: [] }) as unknown as ProblemView

describe('문제 고르기 선택', () => {
  it('한 문제를 누르면 골라지고 다시 누르면 빠진다', () => {
    const once = toggleSelected({}, problem(1))
    expect(Object.keys(once)).toEqual(['1'])
    expect(toggleSelected(once, problem(1))).toEqual({})
  })

  it('전체 선택은 보이는 문제만 고르고, 이미 다 골랐으면 보이는 문제만 뺀다', () => {
    const list = [problem(1), problem(2)]
    const kept = { 9: problem(9) }
    const all = toggleAll(kept, list)
    expect(allSelected(all, list)).toBe(true)
    expect(Object.keys(toggleAll(all, list))).toEqual(['9'])
  })

  it('빈 목록은 전체 선택으로 보지 않는다', () => {
    expect(allSelected({}, [])).toBe(false)
  })

  it('고른 문제를 담을 때 이미 담은 문제는 겹치지 않는다', () => {
    const selection = { 1: problem(1), 2: problem(2) }
    const once = addSelected(emptyDraft(), selection)
    expect(contains(once, 1) && contains(once, 2)).toBe(true)
    expect(addSelected(once, selection).items).toHaveLength(2)
  })
})

describe('편집 도우미', () => {
  it('다음 하위 문항 번호는 본문의 가장 큰 번호 다음이다', () => {
    expect(nextSubMarker('다음을 구하시오.')).toBe('(1) ')
    expect(nextSubMarker('다음을 구하시오.\n(1) 가\n(2) 나')).toBe('(3) ')
  })

  it('줄 맨 앞이 아닌 괄호 숫자는 하위 문항으로 세지 않는다', () => {
    expect(nextSubMarker('식 (5)를 이용하시오.')).toBe('(1) ')
  })

  it('같은 칩을 다시 누르면 조건이 꺼진다', () => {
    expect(toggleChip('', 'CHECK')).toBe('CHECK')
    expect(toggleChip('CHECK', 'CHECK')).toBe('')
    expect(toggleChip('CHECK', 'EXCLUDED')).toBe('EXCLUDED')
  })
})
