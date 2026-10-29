import { describe, expect, it } from 'vitest'
import { findMathAt } from './MarkdownEditor'

describe('커서 자리의 수식 찾기', () => {
  const doc = '넓이는 \\(\\frac{1}{2}ab\\) 이고 둘레는 \\(2\\pi r\\) 이다.'

  it('커서가 수식 안에 있으면 그 수식의 자리와 LaTeX를 준다', () => {
    const at = findMathAt(doc, doc.indexOf('frac'))
    expect(at?.tex).toBe('\\frac{1}{2}ab')
    expect(doc.slice(at!.from, at!.to)).toBe('\\(\\frac{1}{2}ab\\)')
    expect(findMathAt(doc, doc.indexOf('pi'))?.tex).toBe('2\\pi r')
  })

  it('수식 밖이면 null', () => {
    expect(findMathAt(doc, 1)).toBeNull()
    expect(findMathAt(doc, doc.indexOf('둘레'))).toBeNull()
    expect(findMathAt('수식 없음', -1)).toBeNull()
  })
})
