import { describe, expect, it } from 'vitest'
import type { ProblemView } from '../../api/types'
import { addProblem, emptyDraft, insertAfter, move, numbers, replaceAt, replaceWithSelection, setSpace, splitGroups, toRequest } from './draft'

const problem = (id: number, groupId: number | null = null): ProblemView => ({
  id,
  version: 0,
  type: 'SHORT',
  textbook: '○○문제집',
  grade: '중2',
  page: 52,
  originalNumber: String(1100 + id),
  bodyMarkdown: `문제 ${id}`,
  choices: [],
  answer: null,
  answerStatus: 'LATER',
  qualityStatus: 'NORMAL',
  qualityReasons: [],
  group: groupId == null ? null : { id: groupId, stemMarkdown: '공통', figures: [] },
  groupOrder: null,
  figures: [],
  originProblemId: null,
  explanationSummary: null,
  rubric: null,
  difficulty: null,
  essay: false,
  simple: false,
  sourceKind: 'ORIGINAL',
  source: null,
  bookId: null,
  unitId: null,
  typeId: null,
})

describe('문제지 만들기 초안', () => {
  it('같은 묶음 문제는 먼저 담은 묶음 문제 바로 뒤에 들어가 [n~m]으로 묶인다', () => {
    let d = emptyDraft()
    d = addProblem(d, problem(1, 7))
    d = addProblem(d, problem(2))
    d = addProblem(d, problem(3, 7))
    expect(d.items.map((i) => i.problemId)).toEqual([1, 3, 2])
    expect(numbers(d)).toEqual([
      { number: 1, groupRange: '[1~2]' },
      { number: 2, groupRange: '[1~2]' },
      { number: 3, groupRange: null },
    ])
  })

  it('같은 문제는 두 번 담지 않는다', () => {
    const d = addProblem(addProblem(emptyDraft(), problem(1)), problem(1))
    expect(d.items).toHaveLength(1)
  })

  it('끌어서 순서를 바꾸고, 묶음이 떨어지면 알려준다', () => {
    let d = emptyDraft()
    ;[problem(1, 7), problem(2, 7), problem(3)].forEach((p) => (d = addProblem(d, p)))
    d = move(d, 2, 1)
    expect(d.items.map((i) => i.problemId)).toEqual([1, 3, 2])
    expect(splitGroups(d)).toEqual([7])
  })

  it('자동으로 고른 문제로 바꾸면 고른 순서대로 들어가고 조건이 남는다. 바꾸기는 그 자리에 풀이 공간을 유지한다', () => {
    const selection = { mode: 'AUTO' as const, baseBookId: 1, unitIds: [2], bookIds: [1], count: 3, types: null, difficulty: null, bookCounts: null, seed: null }
    let d = { ...addProblem(emptyDraft(), problem(9)), title: '중간고사' }
    d = replaceWithSelection(d, [problem(3), problem(1), problem(2)], selection, [7])
    expect(d.items.map((i) => i.problemId)).toEqual([3, 1, 2])
    expect(d.title).toBe('중간고사')
    expect(d.selection).toEqual(selection)
    expect(d.simpleIds).toEqual([7])
    d = setSpace(d, 1, 'LARGE')
    d = replaceAt(d, 1, problem(5))
    expect(d.items[1]).toMatchObject({ problemId: 5, space: 'LARGE' })
  })

  it('유형 연습지는 회차 제목에서 번호가 1부터 다시 시작하고, 회차 제목·유형 이름이 저장 요청에 들어간다', () => {
    const selection = { mode: 'AUTO' as const, baseBookId: 1, unitIds: [2], bookIds: [1], count: null, types: null, difficulty: null, bookCounts: null, seed: null }
    const d = {
      ...replaceWithSelection(
        emptyDraft(),
        [
          { problem: problem(11), sectionTitle: '유사문제 1회', typeLabel: '도수 구하기' },
          { problem: problem(12), typeLabel: '계급의 크기' },
          { problem: problem(21), sectionTitle: '유사문제 2회', typeLabel: '도수 구하기' },
          { problem: problem(22) },
        ],
        selection,
        [],
      ),
      title: '연습',
      templateId: 1,
    }
    expect(numbers(d).map((n) => n.number)).toEqual([1, 2, 1, 2])
    expect(toRequest(d).items[0]).toEqual({ problemId: 11, space: 'NORMAL', sectionTitle: '유사문제 1회', typeLabel: '도수 구하기' })
    expect(toRequest(d).items[3]).toEqual({ problemId: 22, space: 'NORMAL' })
  })

  it('저장 요청은 이미 담긴 문항은 itemId로, 새 문제는 problemId로 보낸다', () => {
    const d = { ...addProblem(emptyDraft(), problem(5)), title: '중간고사', templateId: 1 }
    d.items.unshift({ itemId: 9, problemId: 4, space: 'LARGE', label: '', preview: '', groupId: null })
    expect(toRequest(d).items).toEqual([
      { itemId: 9, space: 'LARGE' },
      { problemId: 5, space: 'NORMAL' },
    ])
  })

  it('문제를 나누면 뒤 문제가 앞 문제 바로 다음에 들어간다', () => {
    let d = addProblem(addProblem(emptyDraft(), problem(1)), problem(2))
    d = insertAfter(d, 1, problem(9))
    expect(d.items.map((i) => i.problemId)).toEqual([1, 9, 2])
    expect(insertAfter(d, 1, problem(9)).items).toHaveLength(3)
  })
})
