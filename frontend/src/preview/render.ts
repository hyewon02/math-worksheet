import katex from 'katex'
import { isFigureLine, keepLineBreak } from './lineBreaks'

/**
 * 문제 미리보기 렌더러(설계서 7장 "문제가 보이는 형태"). 원고 마크다운을 화면용 HTML로 그린다.
 * Word 결과(Pandoc)와 같게 보이도록 같은 규칙을 따른다.
 * - 빈 줄로 단락을 나누고, 단락 안 줄바꿈은 띄어쓰기(Pandoc soft break와 같음)
 * - 수식 \( \) · \[ \]는 KaTeX. 수식마다 원문 위치(data-start, data-end)를 남겨 클릭해서 고칠 수 있게 한다
 * - `::: bogi` … `:::`는 <보기> 상자, `[그림:이름]`은 그림
 * - LaTeX 표(\begin{tabular}, \begin{table})는 본문에 그대로 저장되어 있다(설계서 13장 10-09). 화면에서 표로 그린다
 * 본문 글자를 바꾸지 않는다. 그리기만 한다.
 */

export interface FigureInfo {
  url: string
  /** 문제지 단 너비 대비 %(30/50/80/100). 미리보기도 같은 비율로 그린다 */
  displayWidth: number
  /** 인쇄 너비(cm). 있으면 단 너비 대비 %보다 먼저 쓴다 */
  widthCm?: number | null
}

export interface RenderOptions {
  /** 그림 이름 → 주소·크기. 없으면 "그림 없음" 자리 표시 */
  figure?: (marker: string) => FigureInfo | undefined
  /** 시험 변환에서 Word 수식으로 바뀌지 않은 LaTeX(빨갛게) */
  failedMath?: string[]
}

const ESCAPES: Record<string, string> = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }

export function escapeHtml(s: string): string {
  return s.replace(/[&<>"']/g, (c) => ESCAPES[c])
}

/** 원문 한 조각과 그 시작 위치 */
interface Span {
  text: string
  start: number
}

export function renderMarkdown(source: string, options: RenderOptions = {}): string {
  return blocks({ text: source, start: 0 })
    .map((b) => renderBlock(b, options))
    .join('')
}

// ---------- 블록 ----------

type Block =
  | { kind: 'para'; span: Span }
  | { kind: 'display'; span: Span; tex: string }
  | { kind: 'bogi'; span: Span }
  | { kind: 'latexTable'; span: Span }
  | { kind: 'pipeTable'; rows: Span[] }

const TABLE_BEGIN = /\\begin\{(table|tabular)\}/g

/** 단락 경계(빈 줄)와 구역(::: bogi, LaTeX 표, 표시 수식)으로 나눈다 */
function blocks(src: Span): Block[] {
  const out: Block[] = []
  const lines = splitLines(src)
  let i = 0
  let para: Span[] = []
  const flush = () => {
    if (para.length > 0) {
      out.push(...paragraphBlocks(join(para)))
      para = []
    }
  }
  while (i < lines.length) {
    const line = lines[i]
    if (/^\s*:::\s*bogi\s*$/.test(line.text)) {
      flush()
      let j = i + 1
      while (j < lines.length && !/^\s*:::\s*$/.test(lines[j].text)) j++
      out.push({ kind: 'bogi', span: join(lines.slice(i + 1, j)) })
      i = j + 1
      continue
    }
    if (isPipeRow(line.text) && i + 1 < lines.length && /^\s*\|?\s*:?-{3,}/.test(lines[i + 1].text)) {
      flush()
      const rows: Span[] = [line]
      let j = i + 2
      while (j < lines.length && isPipeRow(lines[j].text)) rows.push(lines[j++])
      out.push({ kind: 'pipeTable', rows })
      i = j
      continue
    }
    if (line.text.trim() === '') {
      flush()
    } else {
      para.push(line)
    }
    i++
  }
  flush()
  return out
}

/** 단락 안에서 LaTeX 표·표시 수식을 떼어 낸다(표는 줄 중간에서 시작하기도 한다) */
function paragraphBlocks(span: Span): Block[] {
  const out: Block[] = []
  let rest = span
  for (;;) {
    TABLE_BEGIN.lastIndex = 0
    const t = TABLE_BEGIN.exec(rest.text)
    const d = rest.text.indexOf('\\[')
    const tableAt = t ? t.index : -1
    if (tableAt < 0 && d < 0) break
    if (tableAt >= 0 && (d < 0 || tableAt < d)) {
      const endTag = `\\end{${t![1]}}`
      const end = rest.text.indexOf(endTag, tableAt)
      if (end < 0) break
      pushPara(out, sub(rest, 0, tableAt))
      out.push({ kind: 'latexTable', span: sub(rest, tableAt, end + endTag.length) })
      rest = sub(rest, end + endTag.length, rest.text.length)
    } else {
      const end = rest.text.indexOf('\\]', d + 2)
      if (end < 0) break
      pushPara(out, sub(rest, 0, d))
      out.push({ kind: 'display', span: sub(rest, d, end + 2), tex: rest.text.slice(d + 2, end) })
      rest = sub(rest, end + 2, rest.text.length)
    }
  }
  pushPara(out, rest)
  return out
}

/** 단락 앞뒤 공백은 보이지 않는다(Pandoc과 같음). 원문 위치는 유지된다 */
function pushPara(out: Block[], span: Span) {
  if (span.text.trim() !== '') out.push({ kind: 'para', span: trim(span) })
}

function renderBlock(b: Block, o: RenderOptions): string {
  switch (b.kind) {
    case 'para':
      return paragraph(b.span, o)
    case 'display':
      return `<div class="math-display">${math(b.tex, true, b.span, o)}</div>`
    case 'bogi':
      return `<div class="bogi"><div class="bogi-title">&lt;보 기&gt;</div>${b.span.text
        .split('\n')
        .map((_, k) => lineSpan(b.span, k))
        .filter((l) => l.text.trim() !== '')
        .map((l) => `<div class="bogi-item">${inline(l, o)}</div>`)
        .join('')}</div>`
    case 'latexTable':
      return latexTable(b.span, o)
    case 'pipeTable':
      return pipeTable(b.rows, o)
  }
}

/**
 * 단락: 줄바꿈은 Word(Lua 필터)와 같은 규칙으로 살릴 것만 살리고 나머지는 띄어쓰기. 그림만 있는 줄은 따로 놓는다(6-2).
 * 수식 안의 줄바꿈은 나누지 않는다(Pandoc도 수식을 한 덩어리로 읽는다)
 */
function paragraph(span: Span, o: RenderOptions): string {
  const out: string[] = []
  let cur = ''
  let prev: string | null = null
  const close = () => {
    if (cur.trim() !== '') out.push(`<p>${cur}</p>`)
    cur = ''
    prev = null
  }
  for (const line of linesOutsideMath(span)) {
    if (line.text.trim() === '') continue
    if (isFigureLine(line.text)) {
      close()
      out.push(`<div class="figure-line">${inline(line, o)}</div>`)
      continue
    }
    if (prev !== null) cur += keepLineBreak(prev, line.text) ? '<br>' : ' '
    cur += inline(trim(line), o)
    prev = line.text
  }
  close()
  return out.join('')
}

/** 수식 \( \) 밖의 줄바꿈에서만 나눈 줄들(원문 위치 유지) */
function linesOutsideMath(span: Span): Span[] {
  const out: Span[] = []
  let from = 0
  let inMath = false
  for (let k = 0; k < span.text.length; k++) {
    if (span.text.startsWith('\\(', k)) inMath = true
    else if (span.text.startsWith('\\)', k)) inMath = false
    else if (span.text[k] === '\n' && !inMath) {
      out.push(sub(span, from, k))
      from = k + 1
    }
  }
  out.push(sub(span, from, span.text.length))
  return out
}

// ---------- 줄 안 ----------

/** 수식, 그림 표시, 일반 글자. 줄바꿈은 띄어쓰기로 */
function inline(span: Span, o: RenderOptions): string {
  const re = /\\\((.*?)\\\)|\[그림:([^\]]+)\]/gs
  let html = ''
  let last = 0
  for (const m of span.text.matchAll(re)) {
    const at = m.index!
    html += text(span.text.slice(last, at))
    if (m[1] !== undefined) {
      html += math(m[1], false, sub(span, at, at + m[0].length), o)
    } else {
      html += figure(m[2], o)
    }
    last = at + m[0].length
  }
  return html + text(span.text.slice(last))
}

function text(s: string): string {
  // 마크다운 이스케이프(\<보기\>)는 글자만 보인다(Pandoc과 같음)
  return escapeHtml(s.replace(/\\([<>*_\[\]#%&$])/g, '$1')).replace(/\n/g, ' ')
}

/**
 * 화면 수식(KaTeX)이 모르는 명령. Word(Pandoc)는 그대로 그리므로 화면에서만 같은 모양으로 바꿔 그린다(본문은 그대로).
 * 호 기호 \overparen: 11-07 비교 2차에서 화면에서만 깨진 것을 발견(65문제 182수식 중 이것뿐)
 */
export const KATEX_MACROS: Record<string, string> = {
  '\\overparen': '\\overgroup{#1}',
  '\\wideparen': '\\overgroup{#1}',
}

function math(tex: string, display: boolean, span: Span, o: RenderOptions): string {
  const failed = o.failedMath?.some((f) => f.trim() === tex.trim()) ?? false
  let rendered: string
  try {
    rendered = katex.renderToString(tex, { displayMode: display, throwOnError: true, strict: 'ignore', macros: { ...KATEX_MACROS } })
  } catch {
    // KaTeX가 못 그리는 수식은 원문을 보여주고 표시한다
    return `<span class="math math-error" data-start="${span.start}" data-end="${span.start + span.text.length}" title="수식을 그릴 수 없습니다">${escapeHtml(tex)}</span>`
  }
  const cls = failed ? 'math math-failed' : 'math'
  const title = failed ? ' title="Word 수식으로 바뀌지 않습니다"' : ''
  return `<span class="${cls}" data-start="${span.start}" data-end="${span.start + span.text.length}"${title}>${rendered}</span>`
}

/** 내신형 2단의 단 너비(cm)와 그림 최대 비율(설계서 9장) */
const COLUMN_CM = 8.2
const MAX_FIGURE_PERCENT = 80

/** 문제지처럼 단 너비 대비 비율로 그린다(미리보기 영역 = 한 단) */
function figure(marker: string, o: RenderOptions): string {
  const info = o.figure?.(marker)
  if (!info) return `<span class="figure-missing">[그림 없음: ${escapeHtml(marker)}]</span>`
  const width = info.widthCm
    ? Math.min(MAX_FIGURE_PERCENT, Math.max(10, (info.widthCm / COLUMN_CM) * 100))
    : Number.isFinite(info.displayWidth) ? Math.min(100, Math.max(10, info.displayWidth)) : 50
  return `<img class="figure" src="${escapeHtml(info.url)}" alt="${escapeHtml(marker)}" style="width: ${width}%" />`
}

// ---------- 표 ----------

function isPipeRow(s: string): boolean {
  return /^\s*\|.*\|\s*$/.test(s)
}

function pipeTable(rows: Span[], o: RenderOptions): string {
  const cells = (row: Span) => splitPipe(row)
  const head = cells(rows[0]).map((c) => `<th>${inline(c, o)}</th>`).join('')
  const body = rows
    .slice(1)
    .map((r) => `<tr>${cells(r).map((c) => `<td>${inline(c, o)}</td>`).join('')}</tr>`)
    .join('')
  return `<table class="table"><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table>`
}

function splitPipe(row: Span): Span[] {
  const t = row.text
  const first = t.indexOf('|')
  const last = t.lastIndexOf('|')
  const out: Span[] = []
  let from = first + 1
  for (let k = first + 1; k <= last; k++) {
    if (t[k] === '|' && t[k - 1] !== '\\') {
      out.push(trim(sub(row, from, k)))
      from = k + 1
    }
  }
  return out
}

/** \begin{tabular}{…} 행(\\)·칸(&)·\multicolumn{n}{…}{내용}·\caption{…}. \hline 등 선 명령은 무시 */
function latexTable(span: Span, o: RenderOptions): string {
  const t = span.text
  const caption = /\\caption\{([^}]*)\}/.exec(t)
  const begin = /\\begin\{tabular\}(\[[^\]]*\])?\{/.exec(t)
  const end = t.lastIndexOf('\\end{tabular}')
  if (!begin || end < 0) return `<pre class="latex-raw">${escapeHtml(t)}</pre>`
  const specEnd = closingBrace(t, begin.index + begin[0].length - 1)
  const bodyStart = specEnd + 1
  const body = sub(span, bodyStart, end)
  const rows = splitTop(body, '\\\\')
    .map((r) => stripRules(r))
    .filter((r) => r.text.trim() !== '')
  const html = rows
    .map((r) => {
      const cells = splitTop(r, '&').map((c) => {
        const mc = /^\s*\\multicolumn\{(\d+)\}\{[^}]*\}\{/.exec(c.text)
        if (mc) {
          const open = mc[0].length - 1
          const close = closingBrace(c.text, open)
          return `<td colspan="${mc[1]}">${inline(trim(sub(c, open + 1, close)), o)}</td>`
        }
        return `<td>${inline(trim(c), o)}</td>`
      })
      return `<tr>${cells.join('')}</tr>`
    })
    .join('')
  const cap = caption ? `<caption>${escapeHtml(caption[1])}</caption>` : ''
  return `<table class="table">${cap}<tbody>${html}</tbody></table>`
}

/** 중괄호·수식 밖에 있는 구분자로 자른다 */
function splitTop(span: Span, sep: string): Span[] {
  const t = span.text
  const out: Span[] = []
  let depth = 0
  let inMath = false
  let from = 0
  for (let k = 0; k < t.length; k++) {
    if (t.startsWith('\\(', k)) {
      inMath = true
      k++
    } else if (t.startsWith('\\)', k)) {
      inMath = false
      k++
    } else if (depth === 0 && !inMath && t.startsWith(sep, k)) {
      out.push(sub(span, from, k))
      k += sep.length - 1
      from = k + 1
    } else if (t[k] === '\\') {
      // 명령어 첫 글자나 이스케이프된 글자(\&, \{)는 구분자·중괄호로 보지 않는다
      k++
    } else if (!inMath && t[k] === '{') {
      depth++
    } else if (!inMath && t[k] === '}') {
      depth--
    }
  }
  out.push(sub(span, from, t.length))
  return out
}

function stripRules(r: Span): Span {
  const m = /^(\s*\\(hline|cline\{[^}]*\})\s*)+/.exec(r.text)
  return m ? sub(r, m[0].length, r.text.length) : r
}

function closingBrace(t: string, open: number): number {
  let depth = 0
  for (let k = open; k < t.length; k++) {
    if (t[k] === '{') depth++
    else if (t[k] === '}' && --depth === 0) return k
  }
  return t.length
}

// ---------- 조각 ----------

function sub(s: Span, from: number, to: number): Span {
  return { text: s.text.slice(from, to), start: s.start + from }
}

function trim(s: Span): Span {
  const lead = s.text.length - s.text.trimStart().length
  return { text: s.text.trim(), start: s.start + lead }
}

function splitLines(s: Span): Span[] {
  const out: Span[] = []
  let from = 0
  for (let k = 0; k <= s.text.length; k++) {
    if (k === s.text.length || s.text[k] === '\n') {
      out.push(sub(s, from, k))
      from = k + 1
    }
  }
  return out
}

function lineSpan(s: Span, index: number): Span {
  return splitLines(s)[index]
}

/** 이어진 줄들을 하나로(원문 위치 유지). 줄은 원문에서 연달아 있어야 한다 */
function join(lines: Span[]): Span {
  if (lines.length === 0) return { text: '', start: 0 }
  return { text: lines.map((l) => l.text).join('\n'), start: lines[0].start }
}

/** 정답지에서 수식 표시(\( \)) 없이 뽑힌 수식 답(360^{\circ})은 화면에서만 수식으로 그린다. 저장 글자는 그대로 */
export function answerForDisplay(answer: string): string {
  return answer.includes('\\(') || !/[\\^_{}]/.test(answer) ? answer : `\\(${answer}\\)`
}
