import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, ApiError, query } from '../api/client'
import type { JobView, ReviewStatus, ReviewSummary, WorkStatus } from '../api/types'

const REFRESH_MS = 3000

const LISTS: { status: ReviewStatus; title: string }[] = [
  { status: 'CONVERT_ERROR', title: '수식 변환 오류' },
  { status: 'ON_HOLD', title: '보류' },
  { status: 'REVIEW_PENDING', title: '검수 대기' },
]

/** 작업 현황(설계서 7장): 글자 읽기 진행률, 실패와 다시 시도, 나누기 대기, 검수 대기·보류·수식 변환 오류 */
export default function JobsPage() {
  const [status, setStatus] = useState<WorkStatus | null>(null)
  const [failed, setFailed] = useState<JobView[]>([])
  const [lists, setLists] = useState<Record<string, ReviewSummary[]>>({})
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const [s, f, ...ls] = await Promise.all([
        api.get<WorkStatus>('/api/work-status'),
        api.get<JobView[]>('/api/ocr/jobs' + query({ status: 'FAILED' })),
        ...LISTS.map((l) => api.get<ReviewSummary[]>('/api/review/problems' + query({ status: l.status }))),
      ])
      setStatus(s)
      setFailed(f)
      setLists(Object.fromEntries(LISTS.map((l, i) => [l.status, ls[i]])))
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }, [])

  useEffect(() => {
    load()
    const t = setInterval(load, REFRESH_MS)
    return () => clearInterval(t)
  }, [load])

  const retry = async (id: number) => {
    try {
      await api.post(`/api/ocr/jobs/${id}/retry`)
      load()
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  if (!status) return <div className="page">{error ? <div className="error">{error}</div> : '불러오는 중…'}</div>
  const ocr = status.ocr
  const total = ocr.waiting + ocr.running + ocr.done + ocr.failed
  const keyProblem = failed.some((j) => j.keyProblem)

  return (
    <div className="page">
      <h1>작업 현황</h1>
      {error && <div className="error">{error}</div>}

      <section className="card">
        <h2>글자 읽기</h2>
        <div className="progress">
          <div className="progress-bar" style={{ width: total ? `${(100 * (ocr.done + ocr.failed)) / total}%` : '0%' }} />
        </div>
        <p>
          대기 {ocr.waiting} · 처리 중 {ocr.running} · 완료 {ocr.done} · <span className={ocr.failed ? 'error-text' : ''}>실패 {ocr.failed}</span>
        </p>
        {keyProblem && (
          <div className="error">Mathpix 키에 문제가 있습니다. 서버 PC의 설정 화면에서 API 키를 확인한 뒤 다시 시도해 주세요.</div>
        )}
        {failed.length > 0 && (
          <table className="list">
            <thead>
              <tr>
                <th>사진</th>
                <th>교재</th>
                <th>이유</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {failed.map((j) => (
                <tr key={j.id}>
                  <td>{j.imageName}</td>
                  <td>{j.textbook}</td>
                  <td>{j.error}</td>
                  <td>
                    <button onClick={() => retry(j.id)}>다시 시도</button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      <section className="card">
        <h2>나누기 대기</h2>
        {status.splitPending.length === 0 ? (
          <p className="help">나눌 사진이 없습니다.</p>
        ) : (
          <ul>
            {status.splitPending.map((b) => (
              <li key={b.id}>
                <Link to={`/review/split/${b.id}`}>
                  {b.textbook} · {b.grade} {b.folderName && `(${b.folderName})`}
                </Link>{' '}
                — 사진 {b.images}장 중 {b.splitConfirmed}장 확정
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="card">
        <h2>검수</h2>
        <p>
          검수 대기 {status.review.reviewPending} · 보류 {status.review.onHold} · 수식 변환 오류 {status.review.convertError} · 완료{' '}
          {status.review.done}
        </p>
        {status.review.reviewPending > 0 && (
          <Link className="button primary" to="/review">
            검수 시작
          </Link>
        )}
        {LISTS.map((l) =>
          (lists[l.status] ?? []).length === 0 ? null : (
            <details key={l.status} open={l.status !== 'REVIEW_PENDING'}>
              <summary>
                {l.title} {lists[l.status].length}
              </summary>
              <ul>
                {lists[l.status].map((p) => (
                  <li key={p.id}>
                    <Link to={`/review/problem/${p.id}`}>
                      {p.textbook} {p.originalNumber && `${p.originalNumber}번`}
                    </Link>{' '}
                    <span className="help">{p.preview}</span>
                    {p.holdMemo && <span className="notice-inline"> 메모: {p.holdMemo}</span>}
                  </li>
                ))}
              </ul>
            </details>
          ),
        )}
      </section>
    </div>
  )
}
