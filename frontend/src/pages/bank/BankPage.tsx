import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, ApiError, query } from '../../api/client'
import { GRADES } from '../../api/types'
import type { Page, ProblemType, ProblemView, QualityStatus } from '../../api/types'
import ProblemEditDialog from '../../components/edit/ProblemEditDialog'
import { renderMarkdown } from '../../preview/render'
import { addProblem, contains } from '../compose/draft'
import { useDraft } from '../compose/useDraft'

const CIRCLED = ['①', '②', '③', '④', '⑤']
const TYPE_LABEL: Record<ProblemType, string> = { CHOICE: '객관식', SHORT: '단답형', ESSAY: '서술형' }
const PAGE_SIZE = 20
const STATUS_LABEL: Record<QualityStatus, string> = { NORMAL: '정상', CHECK: '확인 필요', EXCLUDED: '제외' }

interface Filter {
  textbook: string
  grade: string
  type: string
  status: string
  answerMissing: boolean
  q: string
}

const EMPTY: Filter = { textbook: '', grade: '', type: '', status: '', answerMissing: false, q: '' }

/**
 * 문제은행(설계서 7장): 교재·학년·유형·품질 상태·정답 미입력 필터, 본문 검색, 등록 시간순.
 * 카드는 문제지처럼 그리고, 담기·정답 바로 고치기·이상 없음·제외·다시 쓰기를 둔다(휴지통은 없다).
 */
export default function BankPage() {
  const [filter, setFilter] = useState<Filter>(EMPTY)
  const [applied, setApplied] = useState<Filter>(EMPTY)
  const [page, setPage] = useState(0)
  const [result, setResult] = useState<Page<ProblemView> | null>(null)
  const [textbooks, setTextbooks] = useState<string[]>([])
  const [error, setError] = useState<string | null>(null)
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
        <select value={filter.status} onChange={(e) => setFilter({ ...filter, status: e.target.value })}>
          <option value="">정상·확인 필요</option>
          {(Object.keys(STATUS_LABEL) as QualityStatus[]).map((s) => (
            <option key={s} value={s}>
              {STATUS_LABEL[s]}만
            </option>
          ))}
        </select>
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

    </div>
  )
}

/** 정답지에서 수식 표시(\( \)) 없이 뽑힌 수식 답(360^{\circ})은 화면에서만 수식으로 그린다. 저장 글자는 그대로 */
export function answerForDisplay(answer: string): string {
  return answer.includes('\\(') || !/[\\^_{}]/.test(answer) ? answer : `\\(${answer}\\)`
}

function ProblemCard(p: {
  problem: ProblemView
  added: boolean
  onAdd: () => void
  onRemove: () => void
  onChanged: () => void
  onError: (m: string) => void
}) {
  const pr = p.problem
  const figures = [...pr.figures, ...(pr.group?.figures ?? [])]
  const figure = (m: string) => figures.find((f) => f.marker === m)
  const render = (text: string) => ({ __html: renderMarkdown(text, { figure }) })
  const [editing, setEditing] = useState(false)
  const [editTarget, setEditTarget] = useState<ProblemView | null>(null)

  const act = async (path: string) => {
    try {
      await api.post(`/api/problems/${pr.id}/${path}`)
      p.onChanged()
    } catch (e) {
      p.onError((e as ApiError).message)
    }
  }

  /** 복제해서 변형: 새 문제를 만들고 바로 그 문제의 고치기 창을 연다 */
  const variant = async () => {
    try {
      const { id } = await api.post<{ id: number }>(`/api/problems/${pr.id}/variant`)
      setEditTarget(await api.get<ProblemView>(`/api/problems/${id}`))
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
        {pr.qualityStatus !== 'NORMAL' && <span className={pr.qualityStatus === 'CHECK' ? 'badge warning' : 'badge'}>{STATUS_LABEL[pr.qualityStatus]}</span>}
      </header>
      {pr.qualityReasons.length > 0 && <p className="warning-inline">{pr.qualityReasons.join(' · ')}</p>}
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
      {pr.explanationSummary && (
        <details className="summary-line">
          <summary>해설 요약(AI)</summary>
          <div className="rendered" dangerouslySetInnerHTML={render(pr.explanationSummary)} />
        </details>
      )}
      <footer className="row">
        {p.added ? <button onClick={p.onRemove}>담기 취소</button> : <button className="primary" onClick={p.onAdd}>담기</button>}
        <button onClick={() => setEditTarget(pr)}>고치기</button>
        {pr.source && (
          <a className="button" href={pr.source.imageUrl} target="_blank" rel="noreferrer">
            원본 보기
          </a>
        )}
        {pr.qualityStatus !== 'EXCLUDED' && <button onClick={variant}>복제해서 변형</button>}
        {pr.qualityStatus === 'CHECK' && <button onClick={() => act('ok')}>이상 없음</button>}
        {pr.qualityStatus === 'EXCLUDED' ? (
          <button onClick={() => act('reuse')}>다시 쓰기</button>
        ) : (
          <button className="danger" onClick={() => act('exclude')}>
            제외
          </button>
        )}
      </footer>
      {editTarget && (
        <ProblemEditDialog
          problem={editTarget}
          onSaved={() => p.onChanged()}
          onClose={() => {
            setEditTarget(null)
            p.onChanged()
          }}
        />
      )}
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
