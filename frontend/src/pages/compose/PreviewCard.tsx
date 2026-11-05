import type { ProblemView } from '../../api/types'
import { answerForDisplay, renderMarkdown } from '../../preview/render'
import { levelOf } from './difficulty'

const CIRCLED = ['①', '②', '③', '④', '⑤']
const TYPE_LABEL = { CHOICE: '객관식', SHORT: '단답형', ESSAY: '서술형' } as const

/**
 * 시험지 미리보기의 문제 한 개(설계서 7장): 문제지처럼 그리고 난이도·형식·변형 배지, 확인 필요 사유를 보인다.
 * 단추는 부모가 넣는다.
 */
export default function PreviewCard({ problem, fallback }: { problem: ProblemView | undefined; fallback: string }) {
  if (!problem) {
    return <div className="rendered" dangerouslySetInnerHTML={{ __html: renderMarkdown(fallback) }} />
  }
  const figures = [...problem.figures, ...(problem.group?.figures ?? [])]
  const render = (text: string) => ({ __html: renderMarkdown(text, { figure: (m) => figures.find((f) => f.marker === m) }) })
  const level = levelOf(problem.difficulty)
  return (
    <div className="preview-card">
      <div className="row badges">
        <span className={`badge level-${level}`} title={problem.difficulty ? '난이도' : '난이도 없음(중으로 봄)'}>
          {level}
        </span>
        <span className="badge">{TYPE_LABEL[problem.type]}</span>
        {problem.originProblemId != null && <span className="badge">변형</span>}
        {problem.qualityStatus === 'CHECK' && <span className="badge warning">확인 필요</span>}
        {problem.answer == null && <span className="badge warning">정답 없음</span>}
      </div>
      {problem.qualityReasons.length > 0 && <p className="warning-inline">{problem.qualityReasons.join(' · ')}</p>}
      <div className="sheet-column">
        {problem.group && <div className="group-stem rendered" dangerouslySetInnerHTML={render(problem.group.stemMarkdown)} />}
        <div className="rendered" dangerouslySetInnerHTML={render(problem.displayMarkdown ?? problem.bodyMarkdown)} />
        {problem.choices.length > 0 && problem.choices.every((c) => c.imageType) && (
          <div className="image-choices rendered" dangerouslySetInnerHTML={render(problem.choices[0].contentMarkdown)} />
        )}
        {problem.choices.length > 0 && !problem.choices.every((c) => c.imageType) && (
          <ol className="choices">
            {problem.choices.map((c) => (
              <li key={c.number}>
                <span className="circled">{CIRCLED[c.number - 1]}</span>
                <div className="rendered" dangerouslySetInnerHTML={render(c.contentMarkdown)} />
              </li>
            ))}
          </ol>
        )}
      </div>
      {problem.answer && (
        <p className="help">
          정답: <span className="rendered inline" dangerouslySetInnerHTML={render(answerForDisplay(problem.answer))} />
        </p>
      )}
    </div>
  )
}
