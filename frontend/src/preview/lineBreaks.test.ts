import { describe, expect, it } from 'vitest'
import { isFigureLine, keepLineBreak, startsItem } from './lineBreaks'
import { renderMarkdown } from './render'

describe('본문 줄바꿈(Word Lua 필터와 같은 규칙)', () => {
  it('다음 줄이 하위 문항·항목으로 시작하면 줄을 바꾼다', () => {
    expect(keepLineBreak('다음을 구하시오', '(1) 구각형의 내각의 크기의 합')).toBe(true)
    expect(keepLineBreak('옳은 것을 고르시오', 'ㄱ. 두 변의 길이가 같다')).toBe(true)
    expect(keepLineBreak('보기', '① \\(3\\)')).toBe(true)
  })

  it('문장 끝·괄호 줄·짧은 이름 줄 뒤에서 줄을 바꾼다', () => {
    expect(keepLineBreak('삼각형이 있다.', '이때 넓이를 구하시오')).toBe(true)
    expect(keepLineBreak('(단위: 회)', '1반 2반')).toBe(true)
    expect(keepLineBreak('민호', '내가 이겼어')).toBe(true)
  })

  it('그림 옆 좁은 칸에서 끊긴 글은 이어 붙인다', () => {
    expect(keepLineBreak('오른쪽 그림과 같은 삼각기', '둥에서 넓이를 구하시오.')).toBe(false)
    expect(keepLineBreak('원 O 위에 다', '섯 개의 점 \\(\\mathrm{A}\\) 가 있다.')).toBe(false)
  })

  it('번호 뒤에 글자가 바로 붙으면 항목이 아니다', () => {
    expect(startsItem('(1)에서 구한 값')).toBe(false)
    expect(startsItem('(1) 넓이')).toBe(true)
    expect(startsItem('(가) 넓이')).toBe(true)
  })

  it('두 줄 모두 한글이 없으면(숫자 목록) 줄을 바꾼다', () => {
    expect(keepLineBreak('3, 5, 7', '9, 11, 13')).toBe(true)
  })

  it('그림 표시만 있는 줄을 알아본다', () => {
    expect(isFigureLine('[그림:a1]')).toBe(true)
    expect(isFigureLine('[그림:a1] 그림에서')).toBe(false)
  })

  it('화면 미리보기도 살릴 줄바꿈만 살린다', () => {
    const html = renderMarkdown('다음 그림에서 넓이를\n구하시오.\n(1) 삼각형\n(2) 사각형')
    expect(html).toContain('넓이를 구하시오.<br>(1) 삼각형<br>(2) 사각형')
  })
})
