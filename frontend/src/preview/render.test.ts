import { describe, expect, it } from 'vitest'
import { renderMarkdown } from './render'

function dom(html: string): HTMLElement {
  const div = document.createElement('div')
  div.innerHTML = html
  return div
}

describe('문제 미리보기', () => {
  it('인쇄 너비가 있으면 단 너비에 대한 비율로 그리고 80%를 넘지 않는다', () => {
    const at = (widthCm: number) =>
      (dom(renderMarkdown('[그림:a]', { figure: () => ({ url: '/a.png', displayWidth: 30, widthCm }) })).querySelector('img') as HTMLImageElement).style.width
    expect(parseFloat(at(4.1))).toBeCloseTo(50)
    expect(at(20)).toBe('80%')
  })

  it('호 기호(\\overparen)도 화면에서 깨지지 않고 그린다', () => {
    const html = renderMarkdown(String.raw`\(\overparen{\mathrm{AB}}\) 에 대한 중심각`)
    expect(html).not.toContain('math-error')
    expect(html).toContain('katex')
  })

  it('표 칸의 \\% 표시는 글자만 보인다', () => {
    const d = dom(renderMarkdown('\\begin{tabular}{|l|l|}\n\\hline 식 세우기 & 40 \\% \\\\\n\\hline\n\\end{tabular}'))
    expect(d.querySelectorAll('td')[1].textContent).toBe('40 %')
  })

  it('빈 줄로 단락을 나누고 문장 중간에서 끊긴 줄바꿈은 띄어쓰기로 보인다', () => {
    // 짧은 이름 줄("첫 줄")·문장 끝 뒤의 줄바꿈은 Word처럼 살린다(lineBreaks.test.ts). 여기서는 문장 중간 끊김
    const d = dom(renderMarkdown('첫 줄에 있는 글이\n이어지는 줄\n\n다음 단락'))
    const ps = d.querySelectorAll('p')
    expect(ps).toHaveLength(2)
    expect(ps[0].textContent).toBe('첫 줄에 있는 글이 이어지는 줄')
  })

  it('수식마다 원문 위치를 남겨 클릭한 수식을 찾을 수 있다', () => {
    const src = '함수 \\(f(x)=x^{2}\\)의 값'
    const math = dom(renderMarkdown(src)).querySelector('.math') as HTMLElement
    const start = Number(math.dataset.start)
    const end = Number(math.dataset.end)
    expect(src.slice(start, end)).toBe('\\(f(x)=x^{2}\\)')
    expect(math.querySelector('.katex')).not.toBeNull()
  })

  it('보기 상자는 머리글과 항목으로 그린다', () => {
    const d = dom(renderMarkdown('옳은 것은?\n\n::: bogi\nㄱ. 첫째\nㄴ. \\(x>0\\)\n:::'))
    const box = d.querySelector('.bogi')!
    expect(box.querySelector('.bogi-title')!.textContent).toBe('<보 기>')
    expect(box.querySelectorAll('.bogi-item')).toHaveLength(2)
  })

  it('그림 표시는 그림으로, 없는 그림은 자리 표시로 그린다', () => {
    const d = dom(
      renderMarkdown('[그림:p1_1] 와 [그림:p1_2]', {
        figure: (m) => (m === 'p1_1' ? { url: '/api/figures/p1_1', displayWidth: 50 } : undefined),
      }),
    )
    expect(d.querySelector('img')!.getAttribute('src')).toBe('/api/figures/p1_1')
    expect(d.querySelector('.figure-missing')!.textContent).toContain('p1_2')
  })

  it('그림은 고른 크기(단 너비 대비 %)대로 그린다', () => {
    const d = dom(renderMarkdown('[그림:p1_1]', { figure: () => ({ url: '/a.png', displayWidth: 30 }) }))
    expect((d.querySelector('img') as HTMLImageElement).style.width).toBe('30%')
  })

  it('LaTeX 표는 칸 합치기와 수식 칸까지 표로 그린다', () => {
    const src =
      '다음 표를 보시오.\n\\begin{tabular}[t]{|l|l|l|}\n\\hline & \\multicolumn{2}{|c|}{개수} \\\\\n\\hline x & \\(\\left\\{ a \\right.\\) & 3 \\\\\n\\hline\n\\end{tabular}'
    const d = dom(renderMarkdown(src))
    const rows = d.querySelectorAll('table tr')
    expect(rows).toHaveLength(2)
    expect(rows[0].querySelector('td[colspan="2"]')!.textContent).toBe('개수')
    expect(rows[1].querySelectorAll('td')).toHaveLength(3)
    expect(rows[1].querySelector('.math')).not.toBeNull()
    expect(d.querySelector('p')!.textContent).toBe('다음 표를 보시오.')
  })

  it('표 제목이 있는 LaTeX 표도 그린다', () => {
    const src = '\\begin{table}\n\\caption{농도}\n\\begin{tabular}{|l|l|}\n\\hline 서울 & 20 \\\\\n\\hline\n\\end{tabular}\n\\end{table}'
    const d = dom(renderMarkdown(src))
    expect(d.querySelector('caption')!.textContent).toBe('농도')
    expect(d.querySelectorAll('td')).toHaveLength(2)
  })

  it('마크다운 표를 그린다', () => {
    const d = dom(renderMarkdown('| a | b |\n|---|---|\n| 1 | \\(x\\) |'))
    expect(d.querySelectorAll('th')).toHaveLength(2)
    expect(d.querySelectorAll('td .math')).toHaveLength(1)
  })

  it('Word로 바뀌지 않는 수식은 빨갛게, 그릴 수 없는 수식은 원문으로 보인다', () => {
    const d = dom(renderMarkdown('\\(x^{2}\\) 와 \\(\\frac{1}{2\\)', { failedMath: ['x^{2}'] }))
    expect(d.querySelector('.math-failed')).not.toBeNull()
    expect(d.querySelector('.math-error')!.textContent).toBe('\\frac{1}{2')
  })

  it('본문 글자의 HTML은 그대로 글자로 보인다', () => {
    const d = dom(renderMarkdown('<script>alert(1)</script> \\<보기\\>'))
    expect(d.querySelector('script')).toBeNull()
    expect(d.textContent).toBe('<script>alert(1)</script> <보기>')
  })
})
