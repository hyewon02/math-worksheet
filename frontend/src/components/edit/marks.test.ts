import { describe, expect, it } from 'vitest'
import { jamoMarks, lowConfidenceMarks } from './marks'

describe('검수 강조', () => {
  it('모음이 섞인 쪼개진 자모만 강조하고 꼭짓점 이름(ㄱㄴㄷ)은 두지 않는다', () => {
    expect(jamoMarks('각 ㄴㅁㄹㅇㅢ 크기')).toEqual([{ from: 2, to: 7, kind: 'split-jamo' }])
    expect(jamoMarks('삼각형 ㄱㄴㄷ의 넓이')).toEqual([])
  })

  it('첫가끝 자모를 강조한다', () => {
    expect(jamoMarks('ᄀ. 첫째')).toEqual([{ from: 0, to: 1, kind: 'conjoining-jamo' }])
  })

  it('신뢰도 낮은 줄의 글자가 남아 있는 곳을 찾고, 고쳐서 달라지면 찾지 않는다', () => {
    expect(lowConfidenceMarks('앞\n다음 자룔의 최빈값\n뒤', ['다음 자룔의 최빈값'])).toEqual([
      { from: 2, to: 12, kind: 'low-confidence' },
    ])
    expect(lowConfidenceMarks('앞\n다음 자료의 최빈값\n뒤', ['다음 자룔의 최빈값'])).toEqual([])
  })
})
