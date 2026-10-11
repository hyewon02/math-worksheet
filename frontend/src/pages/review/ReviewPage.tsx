import { lazy, Suspense, useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router-dom'
import { api, ApiError, query } from '../../api/client'
import type { Box, CompleteResult, FigureResult, ProblemType, ReviewEdit, ReviewView } from '../../api/types'
import { renderMarkdown } from '../../preview/render'
import { findTables, type LatexTable, MAX_TABLE_COLUMNS, replaceTable } from '../../preview/tables'
import MarkdownEditor, { type EditorHandle } from './MarkdownEditor'
import FigureEditDialog from './FigureEditDialog'
import OriginalView from './OriginalView'

// 수식 편집기(MathLive)는 크므로 수식을 처음 누를 때 불러온다
const MathEditDialog = lazy(() => import('./MathEditDialog'))

const CIRCLED = ['①', '②', '③', '④', '⑤']
const WIDE = 1600
const TYPES: { value: ProblemType; label: string }[] = [
  { value: 'CHOICE', label: '객관식' },
  { value: 'SHORT', label: '단답형' },
  { value: 'ESSAY', label: '서술형' },
]

interface Form {
  type: ProblemType
  body: string
  choices: string[]
  /** 그림형 보기: choices[0]이 [그림:…], 나머지는 빈칸 */
  imageChoices: boolean
  answer: string
  answerLater: boolean
  page: string
  tags: string[]
  groupStem: string | null
}

type Field = 'body' | 'groupStem' | `choice${number}`

/** 검수 화면 ② 문제별 단계(설계서 7장): 원본·편집기·미리보기, 유형·정답·쪽·태그, 그림 넣기, 보류, 검수 완료 */
export default function ReviewPage() {
  const { id } = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const [view, setView] = useState<ReviewView | null>(null)
  const [form, setForm] = useState<Form | null>(null)
  const [dirty, setDirty] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [conflict, setConflict] = useState(false)
  const [flash, setFlash] = useState<string | null>((location.state as { flash?: string } | null)?.flash ?? null)
  const [tab, setTab] = useState<'preview' | 'editor'>('preview')
  const [wide, setWide] = useState(window.innerWidth >= WIDE)
  const [mathEdit, setMathEdit] = useState<{ field: Field; start: number; end: number; tex: string; display: boolean } | null>(null)
  const [cropping, setCropping] = useState(false)
  const [cropBox, setCropBox] = useState<{ imageId: number; box: Box } | null>(null)
  const [pendingFile, setPendingFile] = useState<File | null>(null)
  const [editingFigure, setEditingFigure] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const bodyEditor = useRef<EditorHandle>(null)
  const stemEditor = useRef<EditorHandle>(null)
  const version = useRef(0)

  const apply = useCallback((v: ReviewView) => {
    setView(v)
    version.current = v.version
    setForm({
      type: v.type,
      body: v.bodyMarkdown,
      choices: v.choices,
      imageChoices: v.imageChoices,
      answer: v.answer ?? '',
      // 검수 중인 문제는 정답 칸이 비어 있어도 '나중에 입력'을 미리 체크하지 않는다(검수 완료 때 정답을 요구, 설계서 5장)
      answerLater: v.answerStatus === 'LATER' && !v.answer && (v.status === 'DONE' || v.status === 'CONVERT_ERROR'),
      page: v.page?.toString() ?? '',
      tags: v.tags,
      groupStem: v.group?.stemMarkdown ?? null,
    })
    setDirty(false)
    setConflict(false)
  }, [])

  const load = useCallback(async () => {
    try {
      apply(await api.get<ReviewView>(`/api/review/problems/${id}`))
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }, [apply, id])

  useEffect(() => {
    setView(null)
    load()
  }, [load])

  useEffect(() => {
    const onResize = () => setWide(window.innerWidth >= WIDE)
    window.addEventListener('resize', onResize)
    return () => window.removeEventListener('resize', onResize)
  }, [])

  const update = (patch: Partial<Form>) => {
    setForm((f) => (f ? { ...f, ...patch } : f))
    setDirty(true)
  }

  const edit = (f: Form, confirmChoiceCount = false): ReviewEdit => ({
    version: version.current,
    type: f.type,
    bodyMarkdown: f.body,
    choices: f.type === 'CHOICE' ? f.choices : [],
    imageChoices: f.type === 'CHOICE' && f.imageChoices,
    answer: f.answerLater ? null : f.answer.trim() || null,
    answerLater: f.answerLater,
    page: f.page.trim() ? Number(f.page) : null,
    tags: f.tags,
    groupStem: view?.group && f.groupStem !== view.group.stemMarkdown ? f.groupStem : null,
    groupVersion: view?.group?.version ?? null,
    confirmChoiceCount,
  })

  const fail = (e: unknown) => {
    const err = e as ApiError
    if (err.conflict) setConflict(true)
    setError(err.message)
  }

  const save = async () => {
    if (!form) return
    setBusy(true)
    try {
      apply(await api.put<ReviewView>(`/api/review/problems/${id}`, edit(form)))
      setError(null)
      setFlash('저장했습니다.')
    } catch (e) {
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  const hold = async () => {
    if (!form) return
    const memo = window.prompt('보류 이유를 한 줄로 남겨 주세요(예: 사진이 흐림)', view?.holdMemo ?? '')
    if (memo === null) return
    setBusy(true)
    try {
      if (dirty) apply(await api.put<ReviewView>(`/api/review/problems/${id}`, edit(form)))
      await api.post(`/api/review/problems/${id}/hold`, { version: version.current, memo })
      await goNext('보류했습니다.')
    } catch (e) {
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  const complete = async (confirmChoiceCount = false) => {
    if (!form) return
    setBusy(true)
    try {
      const r = await api.post<CompleteResult>(`/api/review/problems/${id}/complete`, edit(form, confirmChoiceCount))
      const result =
        r.status === 'DONE'
          ? `${view?.originalNumber ?? ''}번 검수 완료 — 문제은행에 넣었습니다.`
          : `${view?.originalNumber ?? ''}번: Word 수식으로 바뀌지 않는 수식이 있어 '수식 변환 오류'로 두었습니다. 작업 현황에서 다시 고칠 수 있습니다.`
      if (r.nextId) navigate(`/review/problem/${r.nextId}`, { state: { flash: result } })
      else navigate('/jobs', { state: { flash: result } })
    } catch (e) {
      const err = e as ApiError
      if (err.status === 400 && err.message.includes('그대로 완료') && window.confirm(`${err.message}\n\n이대로 검수 완료할까요?`)) {
        setBusy(false)
        await complete(true)
        return
      }
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  const goNext = async (message: string) => {
    const next = await api.get<{ id: number | null }>('/api/review/next' + query({ after: id }))
    if (next.id) navigate(`/review/problem/${next.id}`, { state: { flash: message } })
    else navigate('/jobs')
  }

  // 단축키(설계서 7장): Ctrl+Enter 검수 완료, Ctrl+S 저장, Alt+H 보류
  const keys = useRef({ save, complete, hold })
  keys.current = { save, complete, hold }
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
        e.preventDefault()
        keys.current.complete()
      } else if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
        e.preventDefault()
        keys.current.save()
      } else if (e.altKey && e.key.toLowerCase() === 'h') {
        e.preventDefault()
        keys.current.hold()
      }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [])

  // ---------- 그림 ----------

  const figureDone = (r: FigureResult, insert: boolean) => {
    version.current = r.version
    if (insert) {
      const target = r.groupStem ? stemEditor.current : bodyEditor.current
      if (target) target.insertAtCursor(`\n\n[그림:${r.marker}]\n\n`)
      else update(r.groupStem ? { groupStem: `${form?.groupStem ?? ''}\n\n[그림:${r.marker}]` } : { body: `${form?.body ?? ''}\n\n[그림:${r.marker}]` })
    }
    // 그림 목록·version만 새로 받고, 고치던 글은 그대로 둔다
    api.get<ReviewView>(`/api/review/problems/${id}`).then((v) => {
      setView(v)
      version.current = v.version
    })
  }

  /** @param tableIndex 본문의 몇 번째 LaTeX 표를 이 그림으로 바꿀지("표를 그림으로", 설계서 9장). 없으면 커서 자리에 넣는다 */
  const crop = async (displayWidth: number, groupStem: boolean, cleanup: boolean, tableIndex: number | null) => {
    if (!cropBox) return
    try {
      const r = await api.post<FigureResult>(`/api/review/problems/${id}/figures/crop`, {
        version: version.current,
        imageId: cropBox.imageId,
        box: cropBox.box,
        displayWidth,
        groupStem,
        cleanup,
      })
      setCropBox(null)
      setCropping(false)
      if (!wide) setTab('editor')
      if (tableIndex != null && form) {
        // 선생님이 고른 표 글자만 그림 표시로 바꾼다(나머지 본문은 그대로)
        update({ body: replaceTable(form.body, tableIndex, `[그림:${r.marker}]`) })
        figureDone(r, false)
      } else {
        figureDone(r, true)
      }
    } catch (e) {
      fail(e)
    }
  }

  const upload = async (file: File, displayWidth: number, groupStem: boolean) => {
    setPendingFile(null)
    const formData = new FormData()
    formData.append('file', file)
    formData.append('version', String(version.current))
    formData.append('groupStem', String(groupStem))
    formData.append('displayWidth', String(displayWidth))
    try {
      figureDone(await api.post<FigureResult>(`/api/review/problems/${id}/figures/upload`, formData), true)
    } catch (e) {
      fail(e)
    }
  }

  const resizeFigure = async (marker: string, displayWidth: number) => {
    try {
      figureDone(await api.patch<FigureResult>(`/api/review/problems/${id}/figures/${marker}`, { version: version.current, displayWidth }), false)
    } catch (e) {
      fail(e)
    }
  }

  const removeFigure = async (marker: string) => {
    if (!form || !window.confirm(`그림 ${marker}을 뺄까요? 본문의 표시도 함께 지웁니다.`)) return
    try {
      const r = await api.delete<{ version: number }>(`/api/review/problems/${id}/figures/${marker}` + query({ version: version.current }))
      version.current = r.version
      const strip = (s: string) => s.replace(new RegExp(`\\n*\\[그림:${marker}\\]\\n*`, 'g'), '\n\n').trim()
      update({ body: strip(form.body), groupStem: form.groupStem == null ? null : strip(form.groupStem) })
      const v = await api.get<ReviewView>(`/api/review/problems/${id}`)
      setView(v)
      version.current = v.version
    } catch (e) {
      fail(e)
    }
  }

  // ---------- 그리기 ----------

  if (!view || !form) return <div className="page">{error ? <div className="error">{error}</div> : '불러오는 중…'}</div>

  const figure = (m: string) => view.attachedFigures.find((f) => f.marker === m)
  const preview = (field: Field, text: string) => (
    <div
      className="rendered"
      data-field={field}
      onClick={(e) => {
        const el = (e.target as HTMLElement).closest('.math') as HTMLElement | null
        if (!el) return
        const start = Number(el.dataset.start)
        const end = Number(el.dataset.end)
        const src = text.slice(start, end)
        const display = src.startsWith('\\[')
        setMathEdit({ field, start, end, tex: src.slice(2, -2), display })
      }}
      dangerouslySetInnerHTML={{ __html: renderMarkdown(text, { figure, failedMath: view.failedMath }) }}
    />
  )

  const applyMath = (tex: string) => {
    if (!mathEdit) return
    const wrap = (s: string) => s.slice(0, mathEdit.start) + (mathEdit.display ? `\\[${tex}\\]` : `\\(${tex}\\)`) + s.slice(mathEdit.end)
    if (mathEdit.field === 'body') update({ body: wrap(form.body) })
    else if (mathEdit.field === 'groupStem') update({ groupStem: wrap(form.groupStem ?? '') })
    else {
      const k = Number(mathEdit.field.slice(6)) - 1
      update({ choices: form.choices.map((c, i) => (i === k ? wrap(c) : c)) })
    }
    setMathEdit(null)
  }

  const previewPane = (
    <div className="pane preview-pane">
      <p className="help">문제지 한 단 너비로 보여줍니다. 그림 크기도 문제지와 같은 비율입니다.</p>
      <div className="sheet-column">
      {form.groupStem != null && (
        <div className="group-stem">
          <div className="label">공통 지문({view.group!.memberCount}문제가 같이 씀)</div>
          {preview('groupStem', form.groupStem)}
        </div>
      )}
      {preview('body', form.body)}
      {form.type === 'CHOICE' && form.imageChoices && (
        <div className="image-choices">{preview('choice1', form.choices[0] ?? '')}</div>
      )}
      {form.type === 'CHOICE' && !form.imageChoices && (
        <ol className="choices">
          {form.choices.map((c, i) => (
            <li key={i}>
              <span className="circled">{CIRCLED[i]}</span>
              {preview(`choice${i + 1}`, c)}
            </li>
          ))}
        </ol>
      )}
      </div>
      <p className="help">수식을 누르면 고칠 수 있습니다.</p>
    </div>
  )

  const editorPane = (
    <div className="pane editor-pane">
      {form.groupStem != null && (
        <>
          <div className="label">공통 지문 — 고치면 같은 묶음의 문제 모두에 반영됩니다</div>
          <MarkdownEditor ref={stemEditor} value={form.groupStem} onChange={(v) => update({ groupStem: v })} minHeight={80} />
        </>
      )}
      <div className="label">본문</div>
      <MarkdownEditor
        ref={bodyEditor}
        value={form.body}
        onChange={(v) => update({ body: v })}
        lowConfidence={view.lowConfidence.map((l) => l.text)}
      />
      {form.type === 'CHOICE' && (
        <label className="check">
          <input
            type="checkbox"
            checked={form.imageChoices}
            onChange={(e) => {
              const on = e.target.checked
              const count = Math.min(5, Math.max(4, form.choices.length || 5))
              const figure = view.attachedFigures.find((f) => !f.groupStem)
              update({
                imageChoices: on,
                choices: on
                  ? [figure ? `[그림:${figure.marker}]` : '', ...Array(count - 1).fill('')]
                  : Array(count).fill(''),
              })
            }}
          />
          그림형 보기(①~⑤가 각각 그래프 — 보기 영역 전체를 그림 한 장으로)
        </label>
      )}
      {form.type === 'CHOICE' && form.imageChoices && (
        <div className="choice-editor row">
          <label>
            보기 그림
            <select
              value={(form.choices[0] ?? '').replace(/^\[그림:(.*)\]$/, '$1')}
              onChange={(e) => update({ choices: [e.target.value ? `[그림:${e.target.value}]` : '', ...form.choices.slice(1)] })}
            >
              <option value="">고르세요</option>
              {view.attachedFigures
                .filter((f) => !f.groupStem)
                .map((f) => (
                  <option key={f.marker} value={f.marker}>
                    {f.marker}
                  </option>
                ))}
            </select>
          </label>
          <label>
            보기 개수
            <select
              value={form.choices.length}
              onChange={(e) => update({ choices: [form.choices[0] ?? '', ...Array(Number(e.target.value) - 1).fill('')] })}
            >
              <option value={4}>4개(①~④)</option>
              <option value={5}>5개(①~⑤)</option>
            </select>
          </label>
          <span className="help">보기 영역을 "그림 영역 고르기"로 잘라 넣은 뒤 여기서 고르세요.</span>
        </div>
      )}
      {form.type === 'CHOICE' && !form.imageChoices && (
        <div className="choice-editor">
          {form.choices.map((c, i) => (
            <div key={i} className="row">
              <span className="circled">{CIRCLED[i]}</span>
              <input className="grow" value={c} onChange={(e) => update({ choices: form.choices.map((x, k) => (k === i ? e.target.value : x)) })} />
              <button onClick={() => update({ choices: form.choices.filter((_, k) => k !== i) })} title="이 보기 빼기">
                ✕
              </button>
            </div>
          ))}
          {form.choices.length < 5 && <button onClick={() => update({ choices: [...form.choices, ''] })}>보기 더하기</button>}
        </div>
      )}
      <p className="help legend">
        <span className="mark-split-jamo">빨간 바탕</span> 쪼개진 자모 · <span className="mark-conjoining-jamo">보라 바탕</span> 다른 문자 코드 ·{' '}
        <span className="mark-low-confidence">밑줄</span> 확신이 낮은 줄
      </p>
    </div>
  )

  return (
    <div className="review-page">
      <header className="review-header">
        <strong>
          {view.textbook} {view.originalNumber && `${view.originalNumber}번`}
        </strong>
        <StatusBadge status={view.status} />
        {/* 자주 누르는 버튼은 제목 바로 옆에(화면 오른쪽 끝까지 가지 않게) */}
        <div className="action-bar">
          {view.status !== 'DONE' && (
            <button className="primary" onClick={() => complete()} disabled={busy} title="Ctrl+Enter">
              검수 완료 <kbd>Ctrl+Enter</kbd>
            </button>
          )}
          <button onClick={save} disabled={busy} title="Ctrl+S">
            저장 <kbd>Ctrl+S</kbd>
          </button>
          {view.status !== 'DONE' && (
            <button onClick={hold} disabled={busy} title="Alt+H">
              보류 <kbd>Alt+H</kbd>
            </button>
          )}
        </div>
        {dirty && <span className="unsaved">● 고친 내용 저장 안 됨</span>}
        {view.holdMemo && <span className="notice-inline">보류 메모: {view.holdMemo}</span>}
      </header>
      {flash && (
        <div className="ok" onClick={() => setFlash(null)}>
          {flash}
        </div>
      )}
      {error && (
        <div className="error">
          {error} {conflict && <button onClick={load}>최신 내용 불러오기</button>}
        </div>
      )}
      {findTables(form.body)
        .filter((t) => t.columns > MAX_TABLE_COLUMNS)
        .map((t, i) => (
          <div key={`wide-${i}`} className="warning">
            열이 {t.columns}개인 표가 있습니다. 문제지 한 단에 들어가지 않을 수 있으니, 원본 사진에서 표를 잘라 ‘본문의 표를 이 그림으로
            바꾸기’를 고려해 주세요.
          </div>
        ))}
      {view.notices.map((n) => (
        <div key={n} className="warning">
          {n}
        </div>
      ))}
      {view.failedMath.length > 0 && (
        <div className="error">Word 수식으로 바뀌지 않는 수식(미리보기에서 빨간색): {view.failedMath.join(', ')}</div>
      )}

      <div className={wide ? 'review-body wide' : 'review-body'}>
        <section className="pane original-pane">
          <div className="row">
            <button className={cropping ? 'primary' : ''} onClick={() => setCropping(!cropping)}>
              {cropping ? '그림 영역 고르기 끝' : '그림 영역 고르기'}
            </button>
            <label className="button">
              그림 파일 올리기
              <input
                type="file"
                accept="image/png,image/jpeg"
                hidden
                onChange={(e) => {
                  const f = e.target.files?.[0]
                  if (f) setPendingFile(f)
                  e.target.value = ''
                }}
              />
            </label>
          </div>
          {cropping && <p className="help">사진 위를 끌어 그림 영역을 고르거나, 노란 점선 상자(그림 추천)를 누르세요.</p>}
          <OriginalView
            regions={view.regions}
            figureHints={view.figures}
            lowConfidence={view.lowConfidence}
            cropping={cropping}
            onCrop={(imageId, box) => setCropBox({ imageId, box })}
          />
          <FigureList
            view={view}
            onResize={resizeFigure}
            onRemove={removeFigure}
            onInsert={(m, g) => (g ? stemEditor : bodyEditor).current?.insertAtCursor(`\n\n[그림:${m}]\n\n`)}
            onEdit={setEditingFigure}
          />
        </section>

        {wide ? (
          <>
            {editorPane}
            {previewPane}
          </>
        ) : (
          <section className="pane tabbed">
            <div className="tabs">
              <button className={tab === 'preview' ? 'tab active' : 'tab'} onClick={() => setTab('preview')}>
                미리보기
              </button>
              <button className={tab === 'editor' ? 'tab active' : 'tab'} onClick={() => setTab('editor')}>
                편집기
              </button>
            </div>
            {/* 편집기는 탭을 바꿔도 남겨 둔다(커서·그림 넣기 위치 유지) */}
            <div hidden={tab !== 'preview'}>{previewPane}</div>
            <div hidden={tab !== 'editor'}>{editorPane}</div>
          </section>
        )}
      </div>

      <MetaForm form={form} view={view} update={update} />

      {mathEdit && (
        <Suspense fallback={<div className="dialog-backdrop"><div className="dialog">수식 편집기를 불러오는 중…</div></div>}>
          <MathEditDialog tex={mathEdit.tex} onSave={applyMath} onClose={() => setMathEdit(null)} />
        </Suspense>
      )}
      {cropBox && (
        <CropDialog
          groupAvailable={view.group != null}
          tables={findTables(form.body)}
          downscaled={view.regions.some((r) => r.imageId === cropBox.imageId && r.downscaled)}
          onCancel={() => setCropBox(null)}
          onSave={crop}
        />
      )}
      {editingFigure && view.attachedFigures.some((f) => f.marker === editingFigure) && (
        <FigureEditDialog
          problemId={view.id}
          figure={view.attachedFigures.find((f) => f.marker === editingFigure)!}
          version={version.current}
          onSaved={(r) => {
            setEditingFigure(null)
            figureDone(r, false)
          }}
          onClose={() => setEditingFigure(null)}
        />
      )}
      {pendingFile && (
        <CropDialog
          upload
          groupAvailable={view.group != null}
          onCancel={() => setPendingFile(null)}
          onSave={(width, groupStem) => upload(pendingFile, width, groupStem)}
        />
      )}
    </div>
  )
}

function StatusBadge({ status }: { status: ReviewView['status'] }) {
  const label = { SPLIT_PENDING: '나누기 대기', REVIEW_PENDING: '검수 대기', ON_HOLD: '보류', CONVERT_ERROR: '수식 변환 오류', DONE: '완료' }[status]
  return <span className={`badge badge-${status.toLowerCase()}`}>{label}</span>
}

function MetaForm({ form, view, update }: { form: Form; view: ReviewView; update: (p: Partial<Form>) => void }) {
  const [tagInput, setTagInput] = useState('')
  const [tagOptions, setTagOptions] = useState<string[]>([])
  useEffect(() => {
    const t = setTimeout(() => api.get<string[]>('/api/tags' + query({ q: tagInput })).then(setTagOptions).catch(() => undefined), 200)
    return () => clearTimeout(t)
  }, [tagInput])
  const addTag = () => {
    const t = tagInput.trim()
    if (t && !form.tags.includes(t)) update({ tags: [...form.tags, t] })
    setTagInput('')
  }
  const choiceCount = Math.max(form.choices.length, 4)

  return (
    <section className="meta-form card">
      <div className="field">
        <span className="label">유형</span>
        {TYPES.map((t) => (
          <label key={t.value} className="radio">
            <input type="radio" checked={form.type === t.value} onChange={() => update({ type: t.value, answer: '' })} />
            {t.label}
          </label>
        ))}
      </div>
      <div className="field">
        <span className="label">정답</span>
        {form.type === 'CHOICE' ? (
          CIRCLED.slice(0, choiceCount).map((c) => (
            <button
              key={c}
              className={form.answer === c && !form.answerLater ? 'answer active' : 'answer'}
              onClick={() => update({ answer: c, answerLater: false })}
            >
              {c}
            </button>
          ))
        ) : (
          <input
            value={form.answer}
            onChange={(e) => update({ answer: e.target.value, answerLater: false })}
            placeholder={form.type === 'ESSAY' ? '최종 답만' : '정답'}
          />
        )}
        <label className="radio">
          <input type="checkbox" checked={form.answerLater} onChange={(e) => update({ answerLater: e.target.checked })} />
          나중에 입력
        </label>
      </div>
      <div className="field">
        <span className="label">쪽</span>
        <input className="narrow" value={form.page} onChange={(e) => update({ page: e.target.value.replace(/\D/g, '') })} />
        <span className="help">
          {view.textbook} · {view.grade}
        </span>
      </div>
      <div className="field">
        <span className="label">태그</span>
        {form.tags.map((t) => (
          <span key={t} className="chip">
            {t} <button onClick={() => update({ tags: form.tags.filter((x) => x !== t) })}>✕</button>
          </span>
        ))}
        <input
          list="tag-options"
          value={tagInput}
          onChange={(e) => setTagInput(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && addTag()}
          placeholder="예: 킬러, 기출변형"
        />
        <datalist id="tag-options">
          {tagOptions.map((t) => (
            <option key={t} value={t} />
          ))}
        </datalist>
        <button onClick={addTag}>추가</button>
      </div>
    </section>
  )
}

function FigureList(p: {
  view: ReviewView
  onResize: (marker: string, width: number) => void
  onRemove: (marker: string) => void
  onInsert: (marker: string, groupStem: boolean) => void
  onEdit: (marker: string) => void
}) {
  if (p.view.attachedFigures.length === 0) return null
  return (
    <div className="figure-list">
      <div className="label">넣은 그림</div>
      {p.view.attachedFigures.map((f) => (
        <div key={f.marker} className="figure-item">
          <img src={f.url} alt={f.marker} />
          <div>
            <div>
              {f.marker} {f.groupStem && <span className="help">(공통 지문)</span>}
              {!f.inBody && <span className="warning-inline"> 본문에 없음</span>}
            </div>
            <select value={f.displayWidth} onChange={(e) => p.onResize(f.marker, Number(e.target.value))}>
              {[30, 50, 80, 100].map((w) => (
                <option key={w} value={w}>
                  단 너비의 {w}%
                </option>
              ))}
            </select>
            {!f.inBody && <button onClick={() => p.onInsert(f.marker, f.groupStem)}>본문 커서 자리에 넣기</button>}
            <button onClick={() => p.onEdit(f.marker)} title="흑백 정리, 돌리기, 지우개">
              손질{f.recipe ? ' ✓' : ''}
            </button>
            <button className="danger" onClick={() => p.onRemove(f.marker)}>
              빼기
            </button>
          </div>
        </div>
      ))}
    </div>
  )
}

function CropDialog(p: {
  upload?: boolean
  groupAvailable: boolean
  tables?: LatexTable[]
  downscaled?: boolean
  onCancel: () => void
  onSave: (width: number, groupStem: boolean, cleanup: boolean, tableIndex: number | null) => void
}) {
  const [tableIndex, setTableIndex] = useState<number | null>(null)
  const [width, setWidth] = useState(50)
  const [groupStem, setGroupStem] = useState(false)
  // 폰 사진의 회색 배경은 인쇄에서 회색으로 나온다. 사진에서 잘라낼 때는 흑백 정리를 기본으로 켠다(설계서 9장)
  const [cleanup, setCleanup] = useState(!p.upload)
  return (
    <div className="dialog-backdrop" onClick={p.onCancel}>
      <div className="dialog" onClick={(e) => e.stopPropagation()}>
        <h2>{p.upload ? '그림 파일 넣기' : '그림으로 넣기'}</h2>
        <label>
          문제지에서 크기
          <select value={width} onChange={(e) => setWidth(Number(e.target.value))}>
            {[30, 50, 80, 100].map((w) => (
              <option key={w} value={w}>
                단 너비의 {w}%
              </option>
            ))}
          </select>
        </label>
        {!p.upload && (
          <label className="check">
            <input type="checkbox" checked={cleanup} onChange={(e) => setCleanup(e.target.checked)} />
            흑백 정리(회색 배경을 하얗게, 선을 진하게) — 처음 그림은 남아서 나중에 끌 수 있습니다
          </label>
        )}
        {p.downscaled && (
          <p className="warning">이 사진은 검수가 끝나 원본을 줄여 보관 중입니다. 지금 자르면 그림 화질이 조금 떨어질 수 있습니다.</p>
        )}
        {!p.upload && (p.tables?.length ?? 0) > 0 && (
          <label>
            표를 그림으로
            <select value={tableIndex ?? ''} onChange={(e) => setTableIndex(e.target.value === '' ? null : Number(e.target.value))}>
              <option value="">바꾸지 않음(커서 자리에 그림 넣기)</option>
              {p.tables!.map((t, k) => (
                <option key={k} value={k}>
                  본문의 {k + 1}번째 표({t.columns}열)를 이 그림으로 바꾸기
                </option>
              ))}
            </select>
          </label>
        )}
        {p.groupAvailable && (
          <label className="check">
            <input type="checkbox" checked={groupStem} onChange={(e) => setGroupStem(e.target.checked)} />
            공통 지문의 그림(같은 묶음 문제가 함께 씀)
          </label>
        )}
        <p className="help">
          {p.upload ? '올린 그림을 넣고' : '원본 사진 해상도로 잘라 넣고'}, 편집기 커서 자리에 그림 표시를 넣습니다. 크기는 넣은 뒤에도
          ‘넣은 그림’에서 바꿀 수 있습니다.
        </p>
        <div className="row">
          <button
            className="primary"
            onClick={() => {
              if (
                tableIndex != null &&
                !window.confirm(`본문의 ${tableIndex + 1}번째 표 글자를 지우고 그 자리에 이 그림을 넣습니다. 계속할까요?`)
              ) {
                return
              }
              p.onSave(width, groupStem, cleanup, tableIndex)
            }}
          >
            넣기
          </button>
          <button onClick={p.onCancel}>취소</button>
        </div>
      </div>
    </div>
  )
}
