import { describe, expect, it } from 'vitest'
import type { AiCheckJob } from '../../api/types'
import { aiCheckLine, won } from './aiChecks'

const job = (over: Partial<AiCheckJob>): AiCheckJob => ({
  id: 'a',
  state: 'DONE',
  total: 3,
  done: 3,
  dollars: 0.01,
  stoppedBy: null,
  problemIds: [1, 2, 3],
  flagged: [],
  ...over,
})

describe('뽑힌 문제 AI 확인 안내', () => {
  it('할 일이 없었으면 아무것도 보이지 않는다', () => {
    expect(aiCheckLine(job({ total: 0, done: 0, problemIds: [] }))).toBeNull()
  })

  it('진행 중이면 몇 문제째인지와 비용을 원으로 보여 준다', () => {
    expect(aiCheckLine(job({ state: 'RUNNING', done: 1 }))).toContain('AI 확인 중 1/3문제 · 약 15원')
  })

  it('끝나면 새로 생긴 확인 필요 수를 알려 준다', () => {
    expect(aiCheckLine(job({ flagged: [2] }))).toContain('확인 필요 1문제가 새로 생겼습니다')
  })

  it('키가 없으면 건너뛰었고 정답지 풀이 앞부분을 쓴다고 알려 준다', () => {
    expect(aiCheckLine(job({ state: 'NO_KEY' }))).toContain('정답지 풀이 앞부분')
  })

  it('월 한도에 닿으면 멈춘 이유를 알려 준다', () => {
    expect(aiCheckLine(job({ state: 'LIMIT', stoppedBy: '이번 달 사용 요금이 한도에 닿아 멈췄습니다.' }))).toContain('한도에 닿아')
  })

  it('1원이 안 되는 비용은 1원 미만으로 쓴다', () => {
    expect(won(0.0002)).toBe('1원 미만')
    expect(won(0)).toBe('약 0원')
  })
})
