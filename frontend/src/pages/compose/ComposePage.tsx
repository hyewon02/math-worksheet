import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api, ApiError } from '../../api/client'
import type { GenerationResult, SpaceSize, TemplateView, WorksheetView } from '../../api/types'
import { renderMarkdown } from '../../preview/render'
import { findTables, MAX_TABLE_COLUMNS } from '../../preview/tables'
import { emptyDraft, fromWorksheet, move, numbers, removeAt, setSpace, splitGroups, toRequest } from './draft'
import { useDraft } from './useDraft'

const SPACES: { value: SpaceSize; label: string }[] = [
  { value: 'SMALL', label: '작게' },
  { value: 'NORMAL', label: '보통' },
  { value: 'LARGE', label: '크게' },
]

/** 목록 미리보기는 그림을 숨긴다(두 줄만 보임). 그림 정보만 넘겨 "그림 없음" 표시가 뜨지 않게 한다 */
const previewFigure = (marker: string) => ({ url: `/api/figures/${marker}`, displayWidth: 30 })

function today(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/**
 * 문제지 만들기(설계서 7장): 담은 문제의 순서(끌어서 바꾸면 번호 자동), 빼기, 문제별 풀이 공간, 제목·날짜·형식,
 * 내려받기(문제지만 / 정답지만 / 둘 다). 만든 Word를 다시 읽어 원고와 비교하고, 다르면 차이를 보여준 뒤
 * "확인했음, 내려받기"를 받는다(시험 직전에 막지 않음, 설계서 13장).
 */
export default function ComposePage() {
  const [draft, setDraft] = useDraft()
  const [templates, setTemplates] = useState<TemplateView[]>([])
  const [dragFrom, setDragFrom] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [conflict, setConflict] = useState(false)
  const [result, setResult] = useState<GenerationResult | null>(null)
  const [accepted, setAccepted] = useState(false)
  const [params, setParams] = useSearchParams()

  // /compose?worksheet=번호: 저장된 문제지를 열어 고친다
  useEffect(() => {
    const id = params.get('worksheet')
    if (!id) return
    api
      .get<WorksheetView>(`/api/worksheets/${id}`)
      .then((w) => {
        setDraft(fromWorksheet(w))
        setParams({}, { replace: true })
      })
      .catch((e) => setError((e as ApiError).message))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [params])

  useEffect(() => {
    api
      .get<TemplateView[]>('/api/templates')
      .then((t) => {
        setTemplates(t)
        if (draft.templateId == null && t.length > 0) setDraft({ ...draft, templateId: t[0].id })
      })
      .catch((e) => setError((e as ApiError).message))
    // 처음 한 번만
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const change = (next: typeof draft) => {
    setDraft(next)
    setResult(null)
  }

  const fail = (e: unknown) => {
    const err = e as ApiError
    setConflict(err.conflict)
    setError(err.message)
  }

  /** 저장(새 문제지면 만들고, 있으면 고친다). 저장하면 담은 문제의 내용이 스냅샷으로 고정된다 */
  const save = async (): Promise<WorksheetView | null> => {
    setError(null)
    const body = toRequest({ ...draft, date: draft.date || today() })
    try {
      const w = draft.worksheetId
        ? await api.put<WorksheetView>(`/api/worksheets/${draft.worksheetId}`, body)
        : await api.post<WorksheetView>('/api/worksheets', body)
      setDraft(fromWorksheet(w))
      return w
    } catch (e) {
      fail(e)
      return null
    }
  }

  const generate = async () => {
    setBusy(true)
    setResult(null)
    setAccepted(false)
    try {
      const w = await save()
      if (!w) return
      setResult(await api.post<GenerationResult>(`/api/worksheets/${w.id}/generate`))
    } catch (e) {
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  const refresh = async (itemId?: number) => {
    if (!draft.worksheetId || draft.version == null) return
    try {
      const w = await api.post<WorksheetView>(`/api/worksheets/${draft.worksheetId}/refresh`, {
        version: draft.version,
        itemIds: itemId ? [itemId] : [],
      })
      change(fromWorksheet(w))
    } catch (e) {
      fail(e)
    }
  }

  const reload = async () => {
    if (!draft.worksheetId) return
    change(fromWorksheet(await api.get<WorksheetView>(`/api/worksheets/${draft.worksheetId}`)))
    setError(null)
    setConflict(false)
  }

  const nums = numbers(draft)
  const broken = splitGroups(draft)
  const outdated = draft.items.filter((i) => i.outdated).length
  const wideTables = draft.items
    .map((it, i) => ({ n: nums[i]?.number, cols: Math.max(0, ...findTables(it.preview).map((t) => t.columns)) }))
    .filter((x) => x.cols > MAX_TABLE_COLUMNS)
  const ready = draft.items.length > 0 && draft.title.trim() !== '' && draft.templateId != null

  return (
    <div className="page compose-page">
      <div className="row">
        <h1 className="grow">문제지 만들기 {draft.number && <span className="help">{draft.number}</span>}</h1>
        <Link to="/bank">문제은행에서 더 담기</Link>
        <button
          onClick={() => {
            if (draft.items.length === 0 || window.confirm('지금 목록을 비우고 새 문제지를 시작할까요? 저장한 문제지는 남아 있습니다.')) {
              change(emptyDraft())
            }
          }}
        >
          새 문제지
        </button>
      </div>

      <section className="card form-grid">
        <label className="grow">
          제목
          <input className="grow" value={draft.title} onChange={(e) => change({ ...draft, title: e.target.value })} placeholder="예: 율현중 1-2 중간고사" />
        </label>
        <label>
          날짜
          <input type="date" value={draft.date || today()} onChange={(e) => change({ ...draft, date: e.target.value })} />
        </label>
        <label>
          형식
          <select value={draft.templateId ?? ''} onChange={(e) => change({ ...draft, templateId: Number(e.target.value) })}>
            {templates.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name}
              </option>
            ))}
          </select>
        </label>
      </section>

      {error && (
        <div className="error">
          {error} {conflict && <button onClick={reload}>최신 내용 불러오기</button>}
        </div>
      )}
      {wideTables.length > 0 && (
        <div className="warning">
          열이 많은 표가 있는 문제: {wideTables.map((w) => `${w.n}번(${w.cols}열)`).join(', ')}. 문제지 한 단에 들어가지 않을 수 있습니다. 검수
          화면에서 ‘표를 그림으로’를 고려해 주세요.
        </div>
      )}
      {broken.length > 0 && <div className="warning">같은 묶음의 문제가 떨어져 있습니다. 공통 지문이 두 번 나가니 이어 붙여 주세요.</div>}
      {outdated > 0 && (
        <div className="notice">
          담은 뒤 문제은행에서 수정된 문제가 {outdated}개 있습니다. 그대로 두면 담을 때 내용으로 만듭니다.{' '}
          <button onClick={() => refresh()}>모두 최신으로 갱신</button>
        </div>
      )}

      {draft.items.length === 0 ? (
        <p className="help">
          아직 담은 문제가 없습니다. <Link to="/bank">문제은행</Link>에서 ‘담기’를 눌러 주세요.
        </p>
      ) : (
        <ol className="compose-list">
          {draft.items.map((it, i) => (
            <li
              key={`${it.itemId ?? 'p'}-${it.problemId}-${i}`}
              className={dragFrom === i ? 'compose-item dragging' : 'compose-item'}
              draggable
              onDragStart={() => setDragFrom(i)}
              onDragOver={(e) => e.preventDefault()}
              onDrop={() => {
                if (dragFrom != null) change(move(draft, dragFrom, i))
                setDragFrom(null)
              }}
              onDragEnd={() => setDragFrom(null)}
            >
              <span className="drag-handle" title="끌어서 순서 바꾸기">
                ⠿
              </span>
              <strong className="number">{nums[i].number}.</strong>
              {nums[i].groupRange && <span className="badge">묶음 {nums[i].groupRange}</span>}
              <div className="grow">
                <div>{it.label}</div>
                <div className="rendered compose-preview" dangerouslySetInnerHTML={{ __html: renderMarkdown(it.preview, { figure: previewFigure }) }} />
              </div>
              {it.outdated && (
                <button onClick={() => refresh(it.itemId)} title="문제은행에서 수정된 내용으로 바꿉니다">
                  수정됨 → 최신으로
                </button>
              )}
              {it.problemDeleted && <span className="warning-inline">원본 삭제됨(담을 때 내용으로 만듦)</span>}
              <select value={it.space} onChange={(e) => change(setSpace(draft, i, e.target.value as SpaceSize))} title="풀이 공간">
                {SPACES.map((s) => (
                  <option key={s.value} value={s.value}>
                    풀이 공간 {s.label}
                  </option>
                ))}
              </select>
              <button onClick={() => change(move(draft, i, i - 1))} disabled={i === 0} title="위로">
                ▲
              </button>
              <button onClick={() => change(move(draft, i, i + 1))} disabled={i === draft.items.length - 1} title="아래로">
                ▼
              </button>
              <button className="danger" onClick={() => change(removeAt(draft, i))}>
                빼기
              </button>
            </li>
          ))}
        </ol>
      )}

      <div className="row">
        <button onClick={save} disabled={busy || !ready}>
          저장
        </button>
        <button className="primary" onClick={generate} disabled={busy || !ready}>
          {busy ? '만드는 중…' : 'Word 문제지 만들기'}
        </button>
        {!ready && draft.items.length > 0 && <span className="help">제목을 입력해 주세요.</span>}
      </div>

      {result && <GenerationPanel result={result} accepted={accepted} onAccept={() => setAccepted(true)} />}
    </div>
  )
}

function GenerationPanel({ result, accepted, onAccept }: { result: GenerationResult; accepted: boolean; onAccept: () => void }) {
  const links = (
    <div className="row">
      <a className="button primary" href={`/api/downloads/${result.token}/both`}>
        문제지·정답지 둘 다(zip)
      </a>
      <a className="button" href={`/api/downloads/${result.token}/student`}>
        문제지만
      </a>
      <a className="button" href={`/api/downloads/${result.token}/answers`}>
        정답지만
      </a>
      <span className="help">1시간 동안 내려받을 수 있습니다.</span>
    </div>
  )
  if (result.ready) {
    return (
      <section className="card">
        <p className="ok">{result.number} 문제지를 만들었습니다. 만든 Word를 다시 읽어 확인했고 원고와 같습니다.</p>
        {links}
      </section>
    )
  }
  const mismatches = [...result.student.mismatches.map((m) => ({ ...m, kind: '문제지' })), ...result.answers.mismatches.map((m) => ({ ...m, kind: '정답지' }))]
  return (
    <section className="card">
      <div className="warning">만든 Word를 다시 읽어 보니 원고와 다른 곳이 있습니다. 확인한 뒤 내려받아 주세요.</div>
      {result.missingFigures.length > 0 && <p className="error-text">빠진 그림: {result.missingFigures.join(', ')}</p>}
      {result.leftovers.length > 0 && <p className="error-text">채우지 못한 머리말 칸: {result.leftovers.join(', ')}</p>}
      {mismatches.map((m, i) => (
        <details key={i} open={i === 0}>
          <summary>
            {m.kind} {m.key}번
          </summary>
          <ul>
            {m.differences.map((d, k) => (
              <li key={k}>
                원고: <code>{d.expected}</code> → Word: <code>{d.actual}</code>
              </li>
            ))}
          </ul>
        </details>
      ))}
      {accepted ? links : <button onClick={onAccept}>확인했음, 내려받기</button>}
    </section>
  )
}
