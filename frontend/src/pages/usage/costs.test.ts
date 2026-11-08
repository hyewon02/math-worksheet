import { describe, expect, it } from 'vitest'
import { dollarText, modelName, shortTime, wonText } from './costs'

describe('사용 요금 표시', () => {
  it('달러를 원으로 어림해 보여 주고 1원이 안 되면 소수 한 자리까지', () => {
    expect(wonText(0)).toBe('0원')
    expect(wonText(0.0002)).toBe('0.3원')
    expect(wonText(1.25)).toBe('1,875원')
  })

  it('작은 금액은 달러도 소수 넷째 자리까지', () => {
    expect(dollarText(0.0054)).toBe('$0.0054')
    expect(dollarText(0.35)).toBe('$0.35')
  })

  it('모델 이름과 시각을 읽기 쉽게', () => {
    expect(modelName('claude-sonnet-5-5')).toBe('AI(중간 모델)')
    expect(shortTime('2026-11-08T15:30:12')).toBe('11-08 15:30')
  })
})
