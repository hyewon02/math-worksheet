import { forwardRef, useEffect, useImperativeHandle, useRef } from 'react'
import { markdown } from '@codemirror/lang-markdown'
import { EditorView, basicSetup } from 'codemirror'
import { Decoration, type DecorationSet, ViewPlugin, type ViewUpdate } from '@codemirror/view'
import { Compartment, RangeSetBuilder } from '@codemirror/state'
import { jamoMarks, lowConfidenceMarks, MARK_TITLES } from './marks'

export interface EditorHandle {
  /** 커서 자리에 글자를 넣는다(그림 표시 등) */
  insertAtCursor: (text: string) => void
  focus: () => void
  /** 커서가 있는 수식 \( … \)의 자리와 LaTeX. 수식 밖이면 null */
  mathAtCursor: () => { from: number; to: number; tex: string } | null
  replaceRange: (from: number, to: number, text: string) => void
  /** 커서 자리(글자 수) */
  cursor: () => number
  /** 마우스로 고른 부분. 고르지 않았으면 null */
  selection: () => { from: number; to: number; text: string } | null
}

/** 글 안에서 pos를 감싸는 \( … \) 수식(표시 포함 자리). 화면 편집용으로만 쓴다 */
export function findMathAt(doc: string, pos: number): { from: number; to: number; tex: string } | null {
  const re = /\\\(([\s\S]*?)\\\)/g
  for (let m = re.exec(doc); m; m = re.exec(doc)) {
    const from = m.index
    const to = m.index + m[0].length
    if (pos >= from && pos <= to) return { from, to, tex: m[1].trim() }
    if (from > pos) break
  }
  return null
}

interface Props {
  value: string
  onChange: (value: string) => void
  /** 신뢰도 낮은 줄 글자(밑줄) */
  lowConfidence?: string[]
  minHeight?: number
}

/**
 * 본문 편집기(CodeMirror). 고칠 때마다 쪼개진 자모·첫가끝 자모·신뢰도 낮은 줄을 다시 찾아 강조한다.
 * 편집기 밖에서 값이 바뀌면(수식 고치기, 다시 불러오기) 그 값으로 맞춘다.
 */
const MarkdownEditor = forwardRef<EditorHandle, Props>(function MarkdownEditor(props, ref) {
  const host = useRef<HTMLDivElement>(null)
  const view = useRef<EditorView | null>(null)
  const onChange = useRef(props.onChange)
  onChange.current = props.onChange
  const marksConfig = useRef(new Compartment())

  useEffect(() => {
    const v = new EditorView({
      parent: host.current!,
      doc: props.value,
      extensions: [
        basicSetup,
        markdown(),
        EditorView.lineWrapping,
        marksConfig.current.of(markPlugin(props.lowConfidence ?? [])),
        EditorView.updateListener.of((u) => {
          if (u.docChanged) onChange.current(u.state.doc.toString())
        }),
        EditorView.theme({ '&': { minHeight: `${props.minHeight ?? 160}px` }, '.cm-scroller': { fontFamily: 'inherit' } }),
      ],
    })
    view.current = v
    return () => v.destroy()
    // 편집기는 한 번만 만든다. 값·강조는 아래에서 맞춘다
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  useEffect(() => {
    const v = view.current
    if (v && v.state.doc.toString() !== props.value) {
      v.dispatch({ changes: { from: 0, to: v.state.doc.length, insert: props.value } })
    }
  }, [props.value])

  useEffect(() => {
    view.current?.dispatch({ effects: marksConfig.current.reconfigure(markPlugin(props.lowConfidence ?? [])) })
  }, [props.lowConfidence])

  useImperativeHandle(ref, () => ({
    insertAtCursor: (text: string) => {
      const v = view.current
      if (!v) return
      const at = v.state.selection.main
      v.dispatch({ changes: { from: at.from, to: at.to, insert: text }, selection: { anchor: at.from + text.length } })
      v.focus()
    },
    focus: () => view.current?.focus(),
    cursor: () => view.current?.state.selection.main.head ?? 0,
    selection: () => {
      const v = view.current
      if (!v) return null
      const { from, to } = v.state.selection.main
      return from === to ? null : { from, to, text: v.state.sliceDoc(from, to) }
    },
    mathAtCursor: () => {
      const v = view.current
      return v ? findMathAt(v.state.doc.toString(), v.state.selection.main.head) : null
    },
    replaceRange: (from: number, to: number, text: string) => {
      const v = view.current
      if (!v) return
      v.dispatch({ changes: { from, to, insert: text }, selection: { anchor: from + text.length } })
      v.focus()
    },
  }))

  return <div className="md-editor" ref={host} />
})

export default MarkdownEditor

function markPlugin(lowConfidence: string[]) {
  return ViewPlugin.fromClass(
    class {
      decorations: DecorationSet

      constructor(v: EditorView) {
        this.decorations = build(v, lowConfidence)
      }

      update(u: ViewUpdate) {
        if (u.docChanged) this.decorations = build(u.view, lowConfidence)
      }
    },
    { decorations: (p) => p.decorations },
  )
}

function build(v: EditorView, lowConfidence: string[]): DecorationSet {
  const text = v.state.doc.toString()
  const marks = [...jamoMarks(text), ...lowConfidenceMarks(text, lowConfidence)].sort((a, b) => a.from - b.from || a.to - b.to)
  const builder = new RangeSetBuilder<Decoration>()
  for (const m of marks) {
    if (m.to > m.from) {
      builder.add(m.from, m.to, Decoration.mark({ class: `mark-${m.kind}`, attributes: { title: MARK_TITLES[m.kind] } }))
    }
  }
  return builder.finish()
}
