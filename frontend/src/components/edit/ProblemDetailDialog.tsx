import { useCallback, useEffect, useState } from 'react'
import { api, ApiError } from '../../api/client'
import type { ProblemView } from '../../api/types'
import PreviewCard from '../../pages/compose/PreviewCard'
import { renderMarkdown } from '../../preview/render'
import ProblemEditDialog from './ProblemEditDialog'

interface Props {
  /** 창을 열 때 보이던 문제 순서. 고치는 동안 목록 조건에서 빠져도 이전·다음으로 오갈 수 있다 */
  ids: number[]
  startId: number
  isAdded: (problemId: number) => boolean
  onToggleAdd: (problem: ProblemView) => void
  /** 문제가 바뀌었을 때 목록을 다시 불러온다 */
  onChanged: () => void
  onClose: () => void
}

/**
 * 자세히 보기(설계서 7장, 11-03): 왼쪽 원본 쪽, 오른쪽 문제·정답·해설·확인 필요 사유. "수정"을 누르면 고치기 화면으로 바뀌고,
 * 저장하면 다음 문제로 넘어갈 수 있다. 담기는 검수가 아니라서 여기서도 품질 상태를 바꾸지 않는다.
 */
export default function ProblemDetailDialog({ ids, startId, isAdded, onToggleAdd, onChanged, onClose }: Props) {
  const [index, setIndex] = useState(Math.max(ids.indexOf(startId), 0))
  const [problem, setProblem] = useState<ProblemView | null>(null)
  const [editing, setEditing] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const id = ids[index]

  const load = useCallback(async () => {
    try {
      setProblem(await api.get<ProblemView>(`/api/problems/${id}`))
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }, [id])

  useEffect(() => {
    setProblem(null)
    load()
  }, [load])

  const hasPrev = index > 0
  const hasNext = index + 1 < ids.length

  const act = async (path: string) => {
    setError(null)
    try {
      await api.post(`/api/problems/${id}/${path}`)
      onChanged()
      await load()
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  const exclude = () => {
    if (window.confirm('이 문제를 제외할까요? 다음 시험지부터 쓰지 않습니다(다시 쓰기로 되돌릴 수 있음).')) act('exclude')
  }

  /** 복제해서 변형: 새 문제를 만들고 바로 그 문제를 고친다 */
  const variant = async () => {
    setError(null)
    try {
      const made = await api.post<{ id: number }>(`/api/problems/${id}/variant`)
      setProblem(await api.get<ProblemView>(`/api/problems/${made.id}`))
      setEditing(true)
      onChanged()
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  if (editing && problem) {
    return (
      <ProblemEditDialog
        problem={problem}
        onSaved={() => onChanged()}
        hasNext={hasNext}
        onSavedNext={() => {
          setEditing(false)
          setIndex(index + 1)
        }}
        onClose={() => {
          setEditing(false)
          onChanged()
          load()
        }}
      />
    )
  }

  const figures = problem ? [...problem.figures, ...(problem.group?.figures ?? [])] : []
  const render = (text: string) => ({ __html: renderMarkdown(text, { figure: (m) => figures.find((f) => f.marker === m) }) })

  return (
    <div className="dialog-backdrop">
      <div className="dialog edit-dialog detail-dialog" onKeyDown={(e) => e.key === 'Escape' && onClose()}>
        <div className="row">
          <h2 className="grow">
            {problem
              ? [problem.textbook, problem.page != null ? `${problem.page}쪽` : null, problem.originalNumber ? `${problem.originalNumber}번` : null].filter(Boolean).join(' ')
              : '문제 불러오는 중'}
          </h2>
          <button disabled={!hasPrev} onClick={() => setIndex(index - 1)}>
            이전
          </button>
          <span className="help">
            {index + 1} / {ids.length}
          </span>
          <button disabled={!hasNext} onClick={() => setIndex(index + 1)}>
            다음
          </button>
          <button onClick={onClose}>닫기</button>
        </div>
        {error && <div className="error">{error}</div>}
        {problem && (
          <>
            <div className="edit-columns">
              <section className="edit-source">
                {problem.source ? (
                  <>
                    <p className="help">원본 {problem.source.printedPage != null ? `${problem.source.printedPage}쪽` : `파일 ${problem.source.filePage}쪽`}</p>
                    <img src={problem.source.imageUrl} alt="원본 쪽" />
                  </>
                ) : (
                  <p className="help">원본 쪽이 없는 문제입니다(직접 만든 문제).</p>
                )}
              </section>
              <section className="edit-form">
                <PreviewCard problem={problem} fallback="" />
                {problem.answer == null && <p className="warning-inline">정답이 없습니다. 수정에서 넣어 주세요.</p>}
                {problem.explanationSummary && (
                  <div className="summary-line">
                    <strong>해설 요약(AI)</strong>
                    <div className="rendered" dangerouslySetInnerHTML={render(problem.explanationSummary)} />
                  </div>
                )}
                {problem.rubric && (
                  <div className="summary-line">
                    <strong>채점 기준</strong>
                    <div className="rendered" dangerouslySetInnerHTML={render(problem.rubric)} />
                  </div>
                )}
              </section>
            </div>
            <div className="row wrap detail-actions">
              <button className="primary" onClick={() => setEditing(true)}>
                수정
              </button>
              {problem.qualityStatus === 'CHECK' && <button onClick={() => act('ok')}>이상 없음</button>}
              <button onClick={() => onToggleAdd(problem)}>{isAdded(problem.id) ? '담기 취소' : '담기'}</button>
              {problem.qualityStatus !== 'EXCLUDED' && <button onClick={variant}>복제해서 변형</button>}
              <span className="grow" />
              {problem.qualityStatus === 'EXCLUDED' ? (
                <button onClick={() => act('reuse')}>다시 쓰기</button>
              ) : (
                <button className="danger" onClick={exclude}>
                  제외
                </button>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  )
}
