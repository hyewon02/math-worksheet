import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api, ApiError, query } from '../../api/client'
import { GRADES } from '../../api/types'
import type { Page, ProblemType, ProblemView, ReviewView } from '../../api/types'
import { renderMarkdown } from '../../preview/render'
import OriginalView from '../review/OriginalView'
import { addProblem, contains } from '../compose/draft'
import { useDraft } from '../compose/useDraft'

const CIRCLED = ['①', '②', '③', '④', '⑤']
const TYPE_LABEL: Record<ProblemType, string> = { CHOICE: '객관식', SHORT: '단답형', ESSAY: '서술형' }
const PAGE_SIZE = 20

interface Filter {
  textbook: string
  grade: string
  type: string
  tag: string
  answerMissing: boolean
  q: string
}

const EMPTY: Filter = { textbook: '', grade: '', type: '', tag: '', answerMissing: false, q: '' }

/**
 * 문제은행(설계서 7장): 교재·학년·유형·태그·정답 미입력 필터, 본문 검색, 등록 시간순.
 * 카드는 문제지처럼 그리고, 담기·원본 보기·복제해서 변형·정답 바로 고치기를 둔다.
 */
export default function BankPage() {
  const [filter, setFilter] = useState<Filter>(EMPTY)
  const [applied, setApplied] = useState<Filter>(EMPTY)
  const [page, setPage] = useState(0)
  const [result, setResult] = useState<Page<ProblemView> | null>(null)
  const [textbooks, setTextbooks] = useState<string[]>([])
  const [error, setError] = useState<string | null>(null)
  const [original, setOriginal] = useState<ReviewView | null>(null)
  const [draft, setDraft] = useDraft()

  const load = useCallback(async () => {
    try {
      setResult(
        await api.get<Page<ProblemView>>(
          '/api/problems' +
            query({ ...applied, answerMissing: applied.answerMissing || undefined, page, size: PAGE_SIZE }),
        ),
      )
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

  const showOriginal = async (id: number) => {
    try {
      setOriginal(await api.get<ReviewView>(`/api/review/problems/${id}`))
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  return (
    <div className="page bank-page">
      <div className="row">
        <h1 className="grow">문제은행</h1>
        <Link className="button primary" to="/compose">
          문제지 만들기 — 담은 문제 {draft.items.length}개
        </Link>
      </div>

      <section className="card filters">
        <select value={filter.textbook} onChange={(e) => setFilter({ ...filter, textbook: e.target.value })}>
          <option value="">모든 교재</option>
          {textbooks.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
        <select value={filter.grade} onChange={(e) => setFilter({ ...filter, grade: e.target.value })}>
          <option value="">모든 학년</option>
          {GRADES.map((g) => (
            <option key={g}>{g}</option>
          ))}
        </select>
        <select value={filter.type} onChange={(e) => setFilter({ ...filter, type: e.target.value })}>
          <option value="">모든 유형</option>
          {(Object.keys(TYPE_LABEL) as ProblemType[]).map((t) => (
            <option key={t} value={t}>
              {TYPE_LABEL[t]}
            </option>
          ))}
        </select>
        <input placeholder="태그" value={filter.tag} onChange={(e) => setFilter({ ...filter, tag: e.target.value })} />
        <label>
          <input type="checkbox" checked={filter.answerMissing} onChange={(e) => setFilter({ ...filter, answerMissing: e.target.checked })} />
          정답 미입력만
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

      {error && <div className="error">{error}</div>}
      {result && (
        <>
          <p className="help">
            {result.totalElements}문제 · 최근 등록 순
          </p>
          <div className="cards">
            {result.content.map((p) => (
              <ProblemCard
                key={p.id}
                problem={p}
                added={contains(draft, p.id)}
                onAdd={() => setDraft(addProblem(draft, p))}
                onRemove={() => setDraft({ ...draft, items: draft.items.filter((i) => i.problemId !== p.id) })}
                onOriginal={() => showOriginal(p.id)}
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

      {original && (
        <div className="dialog-backdrop" onClick={() => setOriginal(null)}>
          <div className="dialog wide" onClick={(e) => e.stopPropagation()}>
            <h2>원본 보기</h2>
            <OriginalView regions={original.regions} figureHints={[]} lowConfidence={[]} cropping={false} onCrop={() => undefined} />
            <button onClick={() => setOriginal(null)}>닫기</button>
          </div>
        </div>
      )}
    </div>
  )
}

function isServerPc(): boolean {
  return ['localhost', '127.0.0.1', '[::1]'].includes(window.location.hostname)
}

function ProblemCard(p: {
  problem: ProblemView
  added: boolean
  onAdd: () => void
  onRemove: () => void
  onOriginal: () => void
  onChanged: () => void
  onError: (m: string) => void
}) {
  const navigate = useNavigate()
  const pr = p.problem
  const figures = [...pr.figures, ...(pr.group?.figures ?? [])]
  const figure = (m: string) => figures.find((f) => f.marker === m)
  const render = (text: string) => ({ __html: renderMarkdown(text, { figure }) })
  const [editing, setEditing] = useState(false)

  const variant = async () => {
    try {
      const r = await api.post<{ id: number }>(`/api/problems/${pr.id}/variant`)
      navigate(`/review/problem/${r.id}`, { state: { flash: '복제했습니다. 숫자를 바꾸고 정답을 새로 넣어 주세요.' } })
    } catch (e) {
      p.onError((e as ApiError).message)
    }
  }

  const remove = async () => {
    if (!window.confirm('이 문제를 휴지통으로 옮길까요? 30일 안에는 휴지통에서 되살릴 수 있습니다.')) return
    try {
      await api.delete(`/api/problems/${pr.id}`)
      p.onChanged()
    } catch (e) {
      p.onError((e as ApiError).message)
    }
  }

  return (
    <article className={p.added ? 'problem-card added' : 'problem-card'}>
      <header className="row">
        <strong>{[pr.textbook, pr.page != null ? `${pr.page}쪽` : null, pr.originalNumber ? `${pr.originalNumber}번` : null].filter(Boolean).join(' ')}</strong>
        <span className="badge">{TYPE_LABEL[pr.type]}</span>
        {pr.originProblemId != null && <span className="badge">변형</span>}
        {pr.tags.map((t) => (
          <span key={t} className="chip">
            {t}
          </span>
        ))}
      </header>
      <div className="sheet-column">
        {pr.group && <div className="group-stem rendered" dangerouslySetInnerHTML={render(pr.group.stemMarkdown)} />}
        <div className="rendered" dangerouslySetInnerHTML={render(pr.bodyMarkdown)} />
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
              <span className="rendered inline" dangerouslySetInnerHTML={render(pr.answer)} />
            ) : (
              <span className="warning-inline">미입력</span>
            )}
          </span>
          <button className="link" onClick={() => setEditing(true)}>
            고치기
          </button>
        </div>
      )}
      <footer className="row">
        {p.added ? <button onClick={p.onRemove}>담기 취소</button> : <button className="primary" onClick={p.onAdd}>담기</button>}
        <button onClick={p.onOriginal}>원본 보기</button>
        <button onClick={variant} title="숫자만 바꾼 문제를 만들 때. 원본은 그대로 둡니다">
          복제해서 변형
        </button>
        <Link to={`/review/problem/${pr.id}`}>본문 고치기</Link>
        {isServerPc() && (
          <button className="danger" onClick={remove}>
            삭제
          </button>
        )}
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
