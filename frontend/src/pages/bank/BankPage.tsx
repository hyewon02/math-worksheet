import { useCallback, useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api, ApiError, query } from '../../api/client'
import { GRADES } from '../../api/types'
import type { Facets, Page, ProblemType, ProblemView, QualityStatus } from '../../api/types'
import ProblemDetailDialog from '../../components/edit/ProblemDetailDialog'
import { answerForDisplay, renderMarkdown } from '../../preview/render'
import { addProblem, contains } from '../compose/draft'
import { useDraft } from '../compose/useDraft'
import type { BookDetail, BookRow } from '../books/books'
import { addSelected, allSelected, toggleAll, toggleChip, toggleSelected, type Selection } from './bank'

const CIRCLED = ['①', '②', '③', '④', '⑤']
const TYPE_LABEL: Record<ProblemType, string> = { CHOICE: '객관식', SHORT: '단답형', ESSAY: '서술형' }
const PAGE_SIZE = 60
const STATUS_LABEL: Record<QualityStatus, string> = { NORMAL: '정상', CHECK: '확인 필요', EXCLUDED: '제외' }

interface Filter {
  textbook: string
  grade: string
  type: string
  status: string
  answerMissing: boolean
  q: string
  bookId: string
  unitId: string
  typeId: string
  difficulty: string
  variants: boolean
}

const EMPTY: Filter = {
  textbook: '',
  grade: '',
  type: '',
  status: '',
  answerMissing: false,
  q: '',
  bookId: '',
  unitId: '',
  typeId: '',
  difficulty: '',
  variants: false,
}

/**
 * 문제은행(설계서 7장): 문제를 직접 고르면서 고치는 화면. 조건 칩(확인 필요·형식·난이도, 개수 표시), 책·단원·유형 거르기, 본문 검색.
 * 카드 → 자세히(원본 쪽과 함께 보기) → 수정. 여러 문제를 골라 한 번에 담거나 제외한다.
 * 담는 것은 검수가 아니다: 품질 상태를 바꾸지 않고, 시험지 미리보기에서 마지막으로 확인한다(14장 11-03).
 */
export default function BankPage() {
  // /bank?book=3: 책 화면의 "이 책의 문제 고르기"
  const [params] = useSearchParams()
  const initial = { ...EMPTY, bookId: params.get('book') ?? '' }
  const [filter, setFilter] = useState<Filter>(initial)
  const [applied, setApplied] = useState<Filter>(initial)
  const [page, setPage] = useState(0)
  const [result, setResult] = useState<Page<ProblemView> | null>(null)
  const [facets, setFacets] = useState<Facets | null>(null)
  const [textbooks, setTextbooks] = useState<string[]>([])
  const [books, setBooks] = useState<BookRow[]>([])
  const [detail, setDetail] = useState<BookDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [selection, setSelection] = useState<Selection>({})
  const [opened, setOpened] = useState<{ ids: number[]; id: number } | null>(null)
  const [draft, setDraft] = useDraft()

  useEffect(() => {
    api.get<BookRow[]>('/api/books').then((rows) => setBooks(rows.filter((b) => b.state === 'DONE'))).catch(() => undefined)
  }, [])

  // 책을 고르면 그 책의 단원·유형으로 더 거를 수 있다
  useEffect(() => {
    setDetail(null)
    if (!filter.bookId) return
    api.get<BookDetail>(`/api/books/${filter.bookId}`).then(setDetail).catch((e) => setError((e as ApiError).message))
  }, [filter.bookId])

  const typeNames = Object.fromEntries((detail?.types ?? []).map((t) => [t.id, t.name]))

  const load = useCallback(async () => {
    const condition = {
      ...applied,
      answerMissing: applied.answerMissing || undefined,
      variants: applied.variants || undefined,
    }
    try {
      const [list, counts] = await Promise.all([
        api.get<Page<ProblemView>>('/api/problems' + query({ ...condition, page, size: PAGE_SIZE })),
        api.get<Facets>('/api/problems/facets' + query(condition)),
      ])
      setResult(list)
      setFacets(counts)
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }, [applied, page])

  useEffect(() => {
    load()
  }, [load])

  useEffect(() => {
    api.get<string[]>('/api/textbooks').then(setTextbooks).catch(() => undefined)
  }, [])

  const search = () => {
    setPage(0)
    setApplied(filter)
  }

  /** 칩은 누르면 바로 거른다 */
  const chip = (key: 'status' | 'type' | 'difficulty', value: string) => {
    const next = { ...filter, [key]: toggleChip(filter[key], value) }
    setFilter(next)
    setApplied({ ...applied, [key]: next[key] })
    setPage(0)
  }

  const toggleAdd = (p: ProblemView) =>
    setDraft(contains(draft, p.id) ? { ...draft, items: draft.items.filter((i) => i.problemId !== p.id) } : addProblem(draft, p))

  const picked = Object.values(selection)

  const addPicked = () => {
    setDraft(addSelected(draft, selection))
    setSelection({})
  }

  const excludePicked = async () => {
    if (!window.confirm(`고른 ${picked.length}문제를 제외할까요? 다음 시험지부터 쓰지 않습니다(다시 쓰기로 되돌릴 수 있음).`)) return
    try {
      for (const p of picked) await api.post(`/api/problems/${p.id}/exclude`)
      setSelection({})
    } catch (e) {
      setError((e as ApiError).message)
    }
    load()
  }

  const list = result?.content ?? []

  return (
    <div className="page bank-page">
      <div className="row">
        <h1 className="grow">문제은행</h1>
        <Link className="button primary" to="/compose">
          문제지 만들기 — 담은 문제 {draft.items.length}개
        </Link>
      </div>

      <section className="card filters">
        {books.length > 0 ? (
          <select value={filter.bookId} onChange={(e) => setFilter({ ...filter, bookId: e.target.value, unitId: '', typeId: '' })}>
            <option value="">모든 책</option>
            {books.map((b) => (
              <option key={b.id} value={b.id}>
                {b.title}
              </option>
            ))}
          </select>
        ) : (
          <select value={filter.textbook} onChange={(e) => setFilter({ ...filter, textbook: e.target.value })}>
            <option value="">모든 교재</option>
            {textbooks.map((t) => (
              <option key={t} value={t}>
                {t}
              </option>
            ))}
          </select>
        )}
        {detail && (
          <select value={filter.unitId} onChange={(e) => setFilter({ ...filter, unitId: e.target.value })}>
            <option value="">모든 단원</option>
            {detail.units.map((u) => (
              <option key={u.id} value={u.id}>
                {u.name}
              </option>
            ))}
          </select>
        )}
        {detail && detail.types.length > 0 && (
          <select value={filter.typeId} onChange={(e) => setFilter({ ...filter, typeId: e.target.value })} title="풀이 유형">
            <option value="">모든 풀이 유형</option>
            {detail.types.map((t) => (
              <option key={t.id} value={t.id}>
                {t.standardUnit} · {t.name}
                {t.representative ? ' (대표)' : ''}
              </option>
            ))}
          </select>
        )}
        <select value={filter.grade} onChange={(e) => setFilter({ ...filter, grade: e.target.value })}>
          <option value="">모든 학년</option>
          {GRADES.map((g) => (
            <option key={g}>{g}</option>
          ))}
        </select>
        <label>
          <input type="checkbox" checked={filter.answerMissing} onChange={(e) => setFilter({ ...filter, answerMissing: e.target.checked })} />
          정답 미입력만
        </label>
        <label>
          <input type="checkbox" checked={filter.variants} onChange={(e) => setFilter({ ...filter, variants: e.target.checked })} />
          변형 문제도 보기
        </label>
        <input
          className="grow"
          placeholder="본문 검색(띄어쓰기는 무시)"
          value={filter.q}
          onChange={(e) => setFilter({ ...filter, q: e.target.value })}
          onKeyDown={(e) => e.key === 'Enter' && search()}
        />
        <button className="primary" onClick={search}>
          찾기
        </button>
        <button
          onClick={() => {
            setFilter(EMPTY)
            setApplied(EMPTY)
            setPage(0)
          }}
        >
          조건 지우기
        </button>
      </section>

      {facets && (
        <section className="card">
          <div className="chips">
            <strong>상태</strong>
            <button className={applied.status === '' ? 'chip active' : 'chip'} onClick={() => applied.status && chip('status', applied.status)}>
              전체 {facets.total}
            </button>
            <button className={applied.status === 'CHECK' ? 'chip warning active' : 'chip warning'} onClick={() => chip('status', 'CHECK')}>
              {STATUS_LABEL.CHECK} {facets.check}
            </button>
            <button className={applied.status === 'EXCLUDED' ? 'chip active' : 'chip'} onClick={() => chip('status', 'EXCLUDED')}>
              {STATUS_LABEL.EXCLUDED} {facets.excluded}
            </button>
          </div>
          <div className="chips">
            <strong>형식</strong>
            {(Object.keys(TYPE_LABEL) as ProblemType[]).map((t) => (
              <button key={t} className={applied.type === t ? 'chip active' : 'chip'} onClick={() => chip('type', t)}>
                {TYPE_LABEL[t]} {facets.types[t] ?? 0}
              </button>
            ))}
          </div>
          <div className="chips">
            <strong>난이도</strong>
            {['하', '중', '상'].map((d) => (
              <button key={d} className={applied.difficulty === d ? 'chip active' : 'chip'} onClick={() => chip('difficulty', d)}>
                {d} {facets.difficulty[d] ?? 0}
              </button>
            ))}
          </div>
        </section>
      )}

      {error && <div className="error">{error}</div>}
      {result && (
        <>
          <div className="row select-all">
            <label>
              <input type="checkbox" checked={allSelected(selection, list)} onChange={() => setSelection(toggleAll(selection, list))} /> 전체 선택
            </label>
            <span className="help">
              {result.totalElements}문제 · {applied.bookId ? '책 순서' : '최근 등록 순'}
            </span>
          </div>
          <div className="cards">
            {list.map((p) => (
              <ProblemCard
                typeName={p.typeId != null ? typeNames[p.typeId] : undefined}
                key={p.id}
                problem={p}
                added={contains(draft, p.id)}
                selected={!!selection[p.id]}
                onSelect={() => setSelection(toggleSelected(selection, p))}
                onToggleAdd={() => toggleAdd(p)}
                onOpen={() => setOpened({ ids: list.map((x) => x.id), id: p.id })}
                onChanged={load}
                onError={setError}
              />
            ))}
          </div>
          {result.totalPages > 1 && (
            <div className="row pager">
              <button disabled={page === 0} onClick={() => setPage(page - 1)}>
                이전
              </button>
              <span>
                {page + 1} / {result.totalPages}
              </span>
              <button disabled={page + 1 >= result.totalPages} onClick={() => setPage(page + 1)}>
                다음
              </button>
            </div>
          )}
        </>
      )}

      {picked.length > 0 && (
        <div className="row select-bar">
          <strong>{picked.length}개 선택</strong>
          <button className="primary" onClick={addPicked}>
            담기
          </button>
          <button className="danger" onClick={excludePicked}>
            제외
          </button>
          <button onClick={() => setSelection({})}>선택 풀기</button>
        </div>
      )}

      {opened && (
        <ProblemDetailDialog
          ids={opened.ids}
          startId={opened.id}
          isAdded={(id) => contains(draft, id)}
          onToggleAdd={toggleAdd}
          onChanged={load}
          onClose={() => setOpened(null)}
        />
      )}
    </div>
  )
}

function ProblemCard(p: {
  problem: ProblemView
  typeName?: string
  added: boolean
  selected: boolean
  onSelect: () => void
  onToggleAdd: () => void
  onOpen: () => void
  onChanged: () => void
  onError: (m: string) => void
}) {
  const pr = p.problem
  const figures = [...pr.figures, ...(pr.group?.figures ?? [])]
  const figure = (m: string) => figures.find((f) => f.marker === m)
  const render = (text: string) => ({ __html: renderMarkdown(text, { figure }) })
  const [editing, setEditing] = useState(false)

  const act = async (path: string) => {
    try {
      await api.post(`/api/problems/${pr.id}/${path}`)
      p.onChanged()
    } catch (e) {
      p.onError((e as ApiError).message)
    }
  }

  const classes = ['problem-card', p.added ? 'added' : '', p.selected ? 'selected' : '', pr.qualityStatus === 'CHECK' ? 'needs-check' : '']

  return (
    <article className={classes.filter(Boolean).join(' ')}>
      <header className="row">
        <input type="checkbox" checked={p.selected} onChange={p.onSelect} aria-label="문제 고르기" />
        <strong>{[pr.textbook, pr.page != null ? `${pr.page}쪽` : null, pr.originalNumber ? `${pr.originalNumber}번` : null].filter(Boolean).join(' ')}</strong>
        <span className="badge">{TYPE_LABEL[pr.type]}</span>
        {pr.difficulty && <span className={`badge level-${pr.difficulty}`}>{pr.difficulty}</span>}
        {p.typeName && <span className="badge" title="풀이 유형">{p.typeName}</span>}
        {pr.originProblemId != null && <span className="badge">변형</span>}
        {pr.qualityStatus !== 'NORMAL' && <span className={pr.qualityStatus === 'CHECK' ? 'badge warning' : 'badge'}>{STATUS_LABEL[pr.qualityStatus]}</span>}
      </header>
      {pr.qualityReasons.length > 0 && <p className="warning-inline">{pr.qualityReasons.join(' · ')}</p>}
      <div className="sheet-column">
        {pr.group && <div className="group-stem rendered" dangerouslySetInnerHTML={render(pr.group.stemMarkdown)} />}
        <div className="rendered" dangerouslySetInnerHTML={render(pr.displayMarkdown ?? pr.bodyMarkdown)} />
        {pr.choices.length > 0 && pr.choices.every((c) => c.imageType) && (
          <div className="image-choices rendered" dangerouslySetInnerHTML={render(pr.choices[0].contentMarkdown)} />
        )}
        {pr.choices.length > 0 && !pr.choices.every((c) => c.imageType) && (
          <ol className="choices">
            {pr.choices.map((c) => (
              <li key={c.number}>
                <span className="circled">{CIRCLED[c.number - 1]}</span>
                <div className="rendered" dangerouslySetInnerHTML={render(c.contentMarkdown)} />
              </li>
            ))}
          </ol>
        )}
      </div>
      {editing ? (
        <AnswerEditor problem={pr} onDone={() => { setEditing(false); p.onChanged() }} onError={p.onError} />
      ) : (
        <div className="row answer-line">
          <span>
            정답:{' '}
            {pr.answer ? (
              <span className="rendered inline" dangerouslySetInnerHTML={render(answerForDisplay(pr.answer))} />
            ) : (
              <span className="warning-inline">미입력</span>
            )}
          </span>
          <button className="link" onClick={() => setEditing(true)}>
            정답 고치기
          </button>
        </div>
      )}
      <footer className="row">
        {p.added ? <button onClick={p.onToggleAdd}>담기 취소</button> : <button className="primary" onClick={p.onToggleAdd}>담기</button>}
        <button onClick={p.onOpen}>자세히</button>
        {pr.qualityStatus === 'CHECK' && <button onClick={() => act('ok')}>이상 없음</button>}
      </footer>
    </article>
  )
}

/** 정답만 고치기(재검수 불필요, 설계서 7장). 화면이 불러온 version으로 보내 다른 선생님 수정과 겹치면 알려준다 */
function AnswerEditor({ problem, onDone, onError }: { problem: ProblemView; onDone: () => void; onError: (m: string) => void }) {
  const [answer, setAnswer] = useState(problem.answer ?? '')
  const save = async (later: boolean, value = answer) => {
    try {
      await api.patch(`/api/problems/${problem.id}/answer`, { answer: later ? null : value, later, version: problem.version })
      onDone()
    } catch (e) {
      onError((e as ApiError).message)
    }
  }
  return (
    <div className="row answer-line">
      {problem.type === 'CHOICE' ? (
        CIRCLED.slice(0, Math.max(problem.choices.length, 4)).map((c) => (
          <button key={c} className={answer === c ? 'answer active' : 'answer'} onClick={() => save(false, c)}>
            {c}
          </button>
        ))
      ) : (
        <>
          <input value={answer} onChange={(e) => setAnswer(e.target.value)} placeholder="정답" />
          <button className="primary" onClick={() => save(false)}>
            저장
          </button>
        </>
      )}
      <button onClick={() => save(true)}>나중에 입력</button>
      <button onClick={onDone}>취소</button>
    </div>
  )
}
