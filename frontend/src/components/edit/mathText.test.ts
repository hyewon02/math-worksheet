import { describe, expect, it } from 'vitest'
import { answerForDisplay, textToTex } from './mathText'

describe('수식 고치기 도우미', () => {
  it('고른 글의 기호는 수식 명령으로, 안의 수식 표시는 풀어서 수식 창에 넣는다', () => {
    expect(textToTex(String.raw`180° × (□)`)).toBe(String.raw`180^{\circ} \times (\square )`)
    expect(textToTex(String.raw`\(n\) 각형`)).toBe(String.raw`n \text{각형}`)
  })

  it('수식 표시 없이 LaTeX 명령만 있는 정답은 수식으로 그리고, 보통 글은 그대로 둔다', () => {
    expect(answerForDisplay(String.raw`8 \pi(\mathrm{~cm})`)).toBe(String.raw`\(8 \pi(\mathrm{~cm})\)`)
    expect(answerForDisplay('60°')).toBe('60°')
    expect(answerForDisplay(String.raw`\(\frac{a}{3}\)`)).toBe(String.raw`\(\frac{a}{3}\)`)
  })
})
