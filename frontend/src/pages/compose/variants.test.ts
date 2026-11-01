import { describe, expect, it } from 'vitest'
import type { ProblemView } from '../../api/types'
import { failureLines, pickForVariants } from './variants'

const p = (id: number, typeId: number | null, extra: Partial<ProblemView> = {}): ProblemView =>
  ({ id, typeId, answer: '3', qualityStatus: 'NORMAL', originProblemId: null, ...extra }) as ProblemView

describe('변형으로 바꿀 문제 고르기', () => {
  it('서로 다른 유형부터 고르고, 정답 없음·확인 필요·이미 변형인 문제는 빼다', () => {
    const list = [p(1, 10), p(2, 10), p(3, 20), p(4, 30, { answer: null }), p(5, 40, { qualityStatus: 'CHECK' }), p(6, 50, { originProblemId: 1 })]
    expect(pickForVariants(list, 2).map((x) => x.id)).toEqual([1, 3])
    expect(pickForVariants(list, 3).map((x) => x.id)).toEqual([1, 3, 2])
    expect(pickForVariants(list, 9)).toHaveLength(3)
  })

  it('실패 이유는 같은 것을 한 번만 보여 준다', () => {
    const job = {
      id: 'a',
      state: 'DONE' as const,
      total: 2,
      done: 2,
      dollars: 0,
      stoppedBy: null,
      results: [{ problemId: 7, variantIds: [], reused: 0, failures: ['검산 불일치', '검산 불일치'] }],
    }
    expect(failureLines(job, (id) => `${id}번`)).toEqual(['7번: 검산 불일치'])
  })
})
