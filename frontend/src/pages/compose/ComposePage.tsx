import { useEffect, useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api, ApiError } from '../../api/client'
import type { AiCheckJob, GenerationResult, ProblemView, SpaceSize, Swapped, TemplateView, WorksheetView } from '../../api/types'
import ProblemEditDialog from '../../components/edit/ProblemEditDialog'
import { renderMarkdown } from '../../preview/render'
import { findTables, MAX_TABLE_COLUMNS } from '../../preview/tables'
import DifficultyBand from './DifficultyBand'
import {
  addProblem,
  emptyDraft,
  fromWorksheet,
  insertAfter,
  move,
  numbers,
  refreshPreview,
  removeAt,
  replaceAt,
  replaceWithSelection,
  setSpace,
  splitGroups,
  toRequest,
} from './draft'
import PreviewCard from './PreviewCard'
import SelectPanel from './SelectPanel'
import { aiCheckLine, runAiCheck } from './aiChecks'
import { failureLines, runVariantJob } from './variants'
import { useDraft } from './useDraft'

const SPACES: { value: SpaceSize; label: string }[] = [
  { value: 'SMALL', label: '작게' },
  { value: 'NORMAL', label: '보통' },
  { value: 'LARGE', label: '크게' },
]

/** 뺀 문제 목록은 두 줄만 보인다. 그림 정보만 넘겨 "그림 없음" 표시가 뜨지 않게 한다 */
const previewFigure = (marker: string) => ({ url: `/api/figures/${marker}`, displayWidth: 30 })

function today(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/**
 * 문제지 만들기(설계서 7장): 문제 고르기(자동 선택·단원 전체) → 미리보기(확인 필요 강조, 바꾸기·고치기·이상 없음·제외,
 * 띠 그래프·번호별 난이도 표) → 담은 문제의 순서(끌어서 바꾸면 번호 자동), 빼기, 문제별 풀이 공간, 제목·날짜·형식,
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
  /** 미리보기에 쓰는 문제 내용(문제 id → 지금 문제은행의 내용) */
  const [views, setViews] = useState<Record<number, ProblemView>>({})
  const [notices, setNotices] = useState<string[]>([])
  const [editing, setEditing] = useState<ProblemView | null>(null)
  const [simpleViews, setSimpleViews] = useState<ProblemView[] | null>(null)

  const ids = draft.items.map((i) => i.problemId).filter((id): id is number => id != null)
  const missing = ids.filter((id) => !views[id])
  useEffect(() => {
    if (missing.length === 0) return
    api
      .get<ProblemView[]>(`/api/problems/batch?ids=${missing.slice(0, 200).join(',')}`)
      .then((list) => setViews((v) => ({ ...v, ...Object.fromEntries(list.map((p) => [p.id, p])) })))
      .catch((e) => setError((e as ApiError).message))
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [missing.join(',')])

  const remember = (p: ProblemView) => setViews((v) => ({ ...v, [p.id]: p }))

  // 뽑힌 문제 AI 확인(설계서 5장 B): 미리보기에 새로 들어온 문제를 서버에 보낸다. 이미 한 문제는 서버가 건너뛴다
  const [aiJob, setAiJob] = useState<AiCheckJob | null>(null)
  const [aiFinished, setAiFinished] = useState<AiCheckJob | null>(null)
  const aiRequested = useRef(new Set<number>())
  useEffect(() => {
    const fresh = ids.filter((id) => !aiRequested.current.has(id))
    if (fresh.length === 0) return
    fresh.forEach((id) => aiRequested.current.add(id))
    runAiCheck(fresh.slice(0, 200), setAiJob)
      .then(async (job) => {
        if (job.problemIds.length > 0) {
          const list = await api.get<ProblemView[]>(`/api/problems/batch?ids=${job.problemIds.join(',')}`)
          setViews((v) => ({ ...v, ...Object.fromEntries(list.map((p) => [p.id, p])) }))
          setAiFinished(job)
        }
      })
      .catch((e) => {
        fresh.forEach((id) => aiRequested.current.delete(id))
        setError(`AI 확인을 하지 못했습니다: ${(e as ApiError).message}`)
      })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ids.join(',')])
  const aiRunning = aiJob?.state === 'RUNNING'
  const viewOf = (problemId: number | null) => (problemId == null ? undefined : views[problemId])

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

  // 이미 저장한 문제지면 AI 결과(해설 요약·확인 필요)가 들어가게 그 문항의 내용을 최신으로 바꾼다
  useEffect(() => {
    if (!aiFinished || !draft.worksheetId || draft.version == null) return
    const touched = new Set(aiFinished.problemIds)
    const itemIds = draft.items.filter((i) => i.itemId != null && i.problemId != null && touched.has(i.problemId)).map((i) => i.itemId as number)
    setAiFinished(null)
    if (itemIds.length === 0) return
    api
      .post<WorksheetView>(`/api/worksheets/${draft.worksheetId}/refresh`, { version: draft.version, itemIds })
      .then((w) => setDraft(fromWorksheet(w)))
      .catch(fail)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [aiFinished])

  /**
   * 이 화면에서 고친 문제는 저장된 문제지의 그 문항에도 바로 반영한다(11-07 비교 2차: 고쳐도 Word에 안 나옴).
   * 다른 곳에서 고친 문제는 전처럼 '모두 최신으로 갱신'을 눌러야 바뀐다(담을 때 내용 유지). 화면의 다른 변경은 그대로 둔다
   */
  const syncSaved = async (base: typeof draft, problemIds: number[]) => {
    if (!base.worksheetId || base.version == null) return
    const itemIds = base.items
      .filter((i) => i.itemId != null && i.problemId != null && problemIds.includes(i.problemId))
      .map((i) => i.itemId as number)
    if (itemIds.length === 0) return
    try {
      const fresh = fromWorksheet(await api.post<WorksheetView>(`/api/worksheets/${base.worksheetId}/refresh`, { version: base.version, itemIds }))
      const byItem = new Map(fresh.items.filter((i) => i.itemId != null).map((i) => [i.itemId, i]))
      setDraft({
        ...base,
        version: fresh.version,
        items: base.items.map((it) => {
          const f = it.itemId != null && itemIds.includes(it.itemId) ? byItem.get(it.itemId) : undefined
          return f ? { ...it, preview: f.preview, outdated: false } : it
        }),
      })
    } catch (e) {
      fail(e)
    }
  }

  /** 다른 문제로 바꾸기: 고른 조건(범위)에서 같은 단원·유형·난이도·형식부터 */
  const swap = async (index: number) => {
    const it = draft.items[index]
    if (!draft.selection || it.problemId == null) return
    try {
      const r = await api.post<Swapped>('/api/compose/swap', { scope: draft.selection, problemId: it.problemId, inSheet: ids })
      if (r.id == null) {
        setNotices([`${index + 1}번: ${r.note ?? '바꿀 문제가 없습니다.'}`])
        return
      }
      const p = await api.get<ProblemView>(`/api/problems/${r.id}`)
      remember(p)
      change(replaceAt(draft, index, p))
      setNotices(r.note ? [`${index + 1}번: ${r.note}`] : [])
    } catch (e) {
      fail(e)
    }
  }

  /** 변형 문제는 같은 원본의 다른 변형으로(저장된 변형이 있으면 그것, 없으면 새로 만든다) */
  const swapVariant = async (index: number) => {
    const v = viewOf(draft.items[index].problemId)
    if (!v || v.originProblemId == null) return
    setNotices([`${index + 1}번: 다른 변형을 만드는 중…`])
    try {
      const job = await runVariantJob([{ problemId: v.originProblemId, count: 1 }], ids, () => undefined)
      const id = job.results[0]?.variantIds[0]
      if (id == null) {
        setNotices(failureLines(job, () => `${index + 1}번`))
        return
      }
      const p = await api.get<ProblemView>(`/api/problems/${id}`)
      remember(p)
      change(replaceAt(draft, index, p))
      setNotices(job.dollars > 0 ? [`${index + 1}번: 새 변형으로 바꿨습니다(AI 비용 약 $${job.dollars.toFixed(2)}).`] : [])
    } catch (e) {
      fail(e)
    }
  }

  /** 이상 없음(확인 필요 해제) / 제외(문제은행에서도 쓰지 않음, 시험지에서 뺀다) */
  const act = async (index: number, path: 'ok' | 'exclude') => {
    const id = draft.items[index].problemId
    if (id == null) return
    if (path === 'exclude' && !window.confirm('이 문제를 제외할까요? 다음 시험지부터도 쓰지 않습니다(문제은행의 다시 쓰기로 되돌릴 수 있음).')) return
    try {
      await api.post(`/api/problems/${id}/${path}`)
      if (path === 'exclude') {
        change(removeAt(draft, index))
        setNotices([`${index + 1}번 문제를 제외하고 시험지에서 뺐습니다.`])
      }
      remember(await api.get<ProblemView>(`/api/problems/${id}`))
    } catch (e) {
      fail(e)
    }
  }

  const showSimple = async () => {
    const list = draft.simpleIds ?? []
    setSimpleViews(list.length ? await api.get<ProblemView[]>(`/api/problems/batch?ids=${list.slice(0, 200).join(',')}`) : [])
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
  const isCheck = (problemId: number | null) => viewOf(problemId)?.qualityStatus === 'CHECK'
  const checkCount = draft.items.filter((it) => isCheck(it.problemId)).length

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
          <input className="grow" value={draft.title} onChange={(e) => change({ ...draft, title: e.target.value })} placeholder="예: ○○중 1-2 중간고사" />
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

      <SelectPanel
        hasItems={draft.items.length > 0}
        onPicked={(entries, request, simpleIds, warnings) => {
          entries.forEach((e) => remember(e.problem))
          change(replaceWithSelection(draft, entries, request, simpleIds))
          setNotices(warnings)
          setSimpleViews(null)
        }}
      />

      {notices.length > 0 && (
        <div className="notice">
          {notices.map((n, i) => (
            <div key={i}>{n}</div>
          ))}
        </div>
      )}
      {aiJob && aiCheckLine(aiJob) && (
        <div className={aiJob.state === 'NO_KEY' || aiJob.state === 'LIMIT' || aiJob.stoppedBy ? 'warning' : 'notice'} role="status">
          {aiRunning && <progress max={aiJob.total} value={aiJob.done} />} {aiCheckLine(aiJob)}
        </div>
      )}
      {checkCount > 0 && (
        <p className="warning-inline">
          확인 필요 {checkCount}문제(노란 테두리): 내용을 보고 고치거나 ‘이상 없음’을 눌러 주세요. 그대로 두어도 만들 수 있습니다.
        </p>
      )}
      <DifficultyBand levels={draft.items.map((it) => viewOf(it.problemId)?.difficulty)} />

      {error && (
        <div className="error">
          {error} {conflict && <button onClick={reload}>최신 내용 불러오기</button>}
        </div>
      )}
      {wideTables.length > 0 && (
        <div className="warning">
          열이 많은 표가 있는 문제: {wideTables.map((w) => `${w.n}번(${w.cols}열)`).join(', ')}. 문제지 한 단에 들어가지 않을 수 있습니다.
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
              className={['compose-item', dragFrom === i ? 'dragging' : '', isCheck(it.problemId) ? 'needs-check' : ''].join(' ')}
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
                {it.sectionTitle && <div className="section-title">{it.sectionTitle}</div>}
                {it.typeLabel && <span className="type-label">{it.typeLabel}</span>}
                <div className="help">{it.label}</div>
                <PreviewCard problem={viewOf(it.problemId)} fallback={it.preview} />
                {it.problemId != null && (
                  <div className="row item-actions">
                    {viewOf(it.problemId)?.originProblemId != null ? (
                      <button onClick={() => swapVariant(i)} title="같은 원본 문제의 다른 변형으로">
                        다른 변형으로 바꾸기
                      </button>
                    ) : (
                      draft.selection && (
                        <button onClick={() => swap(i)} title="같은 단원·유형·난이도에서 다른 문제로">
                          다른 문제로 바꾸기
                        </button>
                      )
                    )}
                    {viewOf(it.problemId) && <button onClick={() => setEditing(viewOf(it.problemId)!)}>고치기</button>}
                    {isCheck(it.problemId) && <button onClick={() => act(i, 'ok')}>이상 없음</button>}
                    <button className="danger" onClick={() => act(i, 'exclude')} title="나쁜 문제: 문제은행에서도 쓰지 않음">
                      제외
                    </button>
                  </div>
                )}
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
              <button onClick={() => change(removeAt(draft, i))} title="이 시험지에서만 뺍니다">
                빼기
              </button>
            </li>
          ))}
        </ol>
      )}

      {(draft.simpleIds?.length ?? 0) > 0 && (
        <details className="card" onToggle={(e) => e.currentTarget.open && simpleViews == null && showSimple()}>
          <summary>뺀 문제 보기: 단순 문제 {draft.simpleIds!.length}개(O/X·용어 빈칸 등)</summary>
          {simpleViews?.map((p) => (
            <div key={p.id} className="row simple-row">
              <div className="grow rendered compose-preview" dangerouslySetInnerHTML={{ __html: renderMarkdown(p.bodyMarkdown, { figure: previewFigure }) }} />
              <button
                disabled={draft.items.some((x) => x.problemId === p.id)}
                onClick={() => {
                  remember(p)
                  change(addProblem(draft, p))
                }}
              >
                넣기
              </button>
            </div>
          ))}
        </details>
      )}

      <div className="row">
        <button onClick={save} disabled={busy || !ready}>
          저장
        </button>
        <button className="primary" onClick={generate} disabled={busy || !ready || aiRunning}>
          {busy ? '만드는 중…' : aiRunning ? 'AI 확인이 끝나면 만들 수 있습니다' : 'Word 문제지 만들기'}
        </button>
        {!ready && draft.items.length > 0 && <span className="help">제목을 입력해 주세요.</span>}
      </div>

      {editing && (
        <ProblemEditDialog
          problem={editing}
          onSaved={(r) => {
            remember(r.problem)
            const next = refreshPreview(draft, r.problem)
            change(next)
            syncSaved(next, [r.problem.id])
          }}
          onSplit={async (firstId, secondId) => {
            try {
              const [first, second] = await Promise.all([
                api.get<ProblemView>(`/api/problems/${firstId}`),
                api.get<ProblemView>(`/api/problems/${secondId}`),
              ])
              remember(first)
              remember(second)
              const next = insertAfter(refreshPreview(draft, first), firstId, second)
              change(next)
              syncSaved(next, [firstId])
            } catch (e) {
              fail(e)
            }
          }}
          onClose={() => setEditing(null)}
        />
      )}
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
            {m.kind} {/^\d/.test(m.key) ? `${m.key}번` : m.key}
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
