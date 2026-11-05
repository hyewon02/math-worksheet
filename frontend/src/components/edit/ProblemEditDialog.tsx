import { useMemo, useRef, useState } from 'react'
import { api, ApiError } from '../../api/client'
import type { EditResult, ProblemType, ProblemView } from '../../api/types'
import { nextSubMarker } from '../../pages/bank/bank'
import { renderMarkdown } from '../../preview/render'
import MarkdownEditor, { type EditorHandle, findMathAt } from './MarkdownEditor'
import MathEditDialog from './MathEditDialog'

const CIRCLED = ['①', '②', '③', '④', '⑤']
const TYPE_LABEL: Record<ProblemType, string> = { CHOICE: '객관식', SHORT: '단답형', ESSAY: '서술형' }

interface Props {
  problem: ProblemView
  onSaved: (result: EditResult) => void
  onClose: () => void
  /** 자세히 보기에서 열었을 때: 저장 뒤 다음 문제로 넘어갈 수 있다 */
  hasNext?: boolean
  onSavedNext?: () => void
}

/** "표" 단추가 넣는 틀. 칸 글자를 바꿔 쓴다 */
const TABLE_TEMPLATE = '\n\\begin{tabular}{|c|c|}\n\\hline 제목 & 제목 \\\\\n\\hline 내용 & 내용 \\\\\n\\hline\n\\end{tabular}\n'

/** 수식 편집 대상: 본문 편집기의 한 자리이거나 보기 칸 하나 */
type MathTarget = { tex: string; apply: (tex: string) => void }

/**
 * 문제 고치기 팝업(설계서 7장): 본문·보기·정답·해설 요약·채점 기준. 왼쪽에 원본 쪽을 띄워 보며 고친다.
 * 원본 본문이 바뀌는 유일한 곳이라 선생님이 쓴 글자를 그대로 보낸다(정리하지 않는다).
 * 저장하면 서버가 Word 수식으로 바뀌는지 보고, 안 되는 수식은 미리보기에 빨갛게 보여 준다.
 */
export default function ProblemEditDialog({ problem, onSaved, onClose, hasNext = false, onSavedNext }: Props) {
  const [type, setType] = useState<ProblemType>(problem.type)
  // 표시 보정이 있으면 보이는 글자로 고친다. 손대지 않고 저장하면 저장 본문은 그대로다
  const shownBody = problem.displayMarkdown ?? problem.bodyMarkdown
  const [body, setBody] = useState(shownBody)
  const [choices, setChoices] = useState<string[]>(problem.choices.map((c) => c.contentMarkdown))
  const [answer, setAnswer] = useState(problem.answer ?? '')
  const [answerLater, setAnswerLater] = useState(problem.answerStatus === 'LATER')
  const [summary, setSummary] = useState(problem.explanationSummary ?? '')
  const [rubric, setRubric] = useState(problem.rubric ?? '')
  const [failedMath, setFailedMath] = useState<string[]>([])
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [math, setMath] = useState<MathTarget | null>(null)
  const [version, setVersion] = useState(problem.version)
  const [savedBody, setSavedBody] = useState(shownBody)
  const [goNext, setGoNext] = useState(hasNext)
  const editor = useRef<EditorHandle>(null)

  const figures = useMemo(() => [...problem.figures, ...(problem.group?.figures ?? [])], [problem])
  const render = (text: string) => ({
    __html: renderMarkdown(text, { figure: (m) => figures.find((f) => f.marker === m), failedMath }),
  })

  const editBodyMath = () => {
    const at = editor.current?.mathAtCursor()
    if (at) {
      setMath({ tex: at.tex, apply: (tex) => editor.current?.replaceRange(at.from, at.to, `\\(${tex}\\)`) })
    } else {
      setMath({ tex: '', apply: (tex) => tex && editor.current?.insertAtCursor(`\\(${tex}\\)`) })
    }
  }

  const choiceAnswerToggle = (c: string) => {
    const picked = answer.split(',').map((s) => s.trim()).filter((s) => CIRCLED.includes(s))
    const next = picked.includes(c) ? picked.filter((s) => s !== c) : [...picked, c]
    setAnswer(CIRCLED.filter((s) => next.includes(s)).join(', '))
    setAnswerLater(false)
  }

  /** 합쳐진 문제 나누기: 커서 자리에서 앞뒤로 나눈다. 글자는 바꾸지 않는다 */
  const split = async () => {
    setError(null)
    if (body !== savedBody) {
      setError('본문을 고쳤습니다. 먼저 저장한 뒤 나눠 주세요.')
      return
    }
    if (editor.current?.mathAtCursor()) {
      setError('수식 안에서는 나눌 수 없습니다. 커서를 수식 밖에 두어 주세요.')
      return
    }
    const at = editor.current?.cursor() ?? 0
    if (!window.confirm('커서 자리에서 두 문제로 나눌까요? 뒤 문제는 정답이 비어 있어 확인 필요로 표시됩니다.')) return
    setSaving(true)
    try {
      await api.post(`/api/problems/${problem.id}/split`, { version, first: body.slice(0, at), second: body.slice(at) })
      onClose()
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setSaving(false)
    }
  }

  /** @param markOk "저장하고 이상 없음": Word 수식 오류가 없을 때만 확인 필요를 지운다 */
  const save = async (markOk = false) => {
    setSaving(true)
    setError(null)
    try {
      const result = await api.put<EditResult>(`/api/problems/${problem.id}`, {
        version,
        type,
        bodyMarkdown: body === shownBody ? problem.bodyMarkdown : body,
        choices: type === 'CHOICE' ? choices : [],
        answer: answerLater ? null : answer,
        answerLater,
        explanationSummary: summary,
        rubric,
      })
      setVersion(result.problem.version)
      setSavedBody(result.problem.displayMarkdown ?? result.problem.bodyMarkdown)
      setFailedMath(result.failedMath)
      if (markOk && result.failedMath.length === 0) {
        await api.post(`/api/problems/${problem.id}/ok`)
      }
      onSaved(result)
      if (result.failedMath.length > 0) {
        setMessage('저장했습니다. 빨갛게 표시된 수식은 Word에서 수식으로 바뀌지 않습니다. 고쳐서 다시 저장해 주세요.')
      } else if (result.warning) {
        setMessage(`저장했습니다. ${result.warning}`)
      } else if (goNext && hasNext && onSavedNext) {
        onSavedNext()
      } else {
        onClose()
      }
    } catch (e) {
      const err = e as ApiError
      setError(err.status === 409 ? '그 사이 다른 곳에서 이 문제를 고쳤습니다. 창을 닫고 다시 열어 주세요.' : err.message)
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="dialog-backdrop">
      <div className="dialog edit-dialog" onKeyDown={(e) => e.key === 'Escape' && !math && onClose()}>
        <div className="row">
          <h2 className="grow">문제 고치기</h2>
          <button onClick={onClose}>닫기</button>
        </div>
        <div className="edit-columns">
          <section className="edit-source">
            {problem.source ? (
              <>
                <p className="help">
                  원본 {problem.source.printedPage != null ? `${problem.source.printedPage}쪽` : `파일 ${problem.source.filePage}쪽`}
                  {problem.originalNumber ? ` · ${problem.originalNumber}번` : ''}
                </p>
                <img src={problem.source.imageUrl} alt="원본 쪽" />
              </>
            ) : (
              <p className="help">원본 쪽이 없는 문제입니다(직접 만든 문제).</p>
            )}
          </section>

          <section className="edit-form">
            <label className="row">
              문제 형식
              <select value={type} onChange={(e) => setType(e.target.value as ProblemType)}>
                {(Object.keys(TYPE_LABEL) as ProblemType[]).map((t) => (
                  <option key={t} value={t}>
                    {TYPE_LABEL[t]}
                  </option>
                ))}
              </select>
            </label>

            <div className="row">
              <strong className="grow">본문</strong>
              <button onClick={() => editor.current?.insertAtCursor('□')} title="커서 자리에 네모 빈칸을 넣습니다">
                □ 빈칸
              </button>
              <button onClick={() => editor.current?.insertAtCursor(`\n${nextSubMarker(body)}`)} title="다음 줄에 다음 소문항 번호를 넣습니다">
                소문항
              </button>
              <button onClick={() => editor.current?.insertAtCursor(TABLE_TEMPLATE)} title="표 틀을 넣습니다">
                표
              </button>
              <button disabled={saving} onClick={split} title="합쳐진 두 문제를 커서 자리에서 나눕니다">
                여기서 나누기
              </button>
              <button onClick={editBodyMath} title="커서가 수식 안에 있으면 그 수식을, 아니면 새 수식을 넣습니다">
                수식 고치기·넣기
              </button>
            </div>
            <MarkdownEditor ref={editor} value={body} onChange={setBody} minHeight={120} />

            {type === 'CHOICE' && (
              <div className="choice-editor">
                <strong>보기</strong>
                {choices.map((c, i) => (
                  <div key={i} className="row">
                    <span className="circled">{CIRCLED[i]}</span>
                    <input
                      className="grow"
                      value={c}
                      onChange={(e) => setChoices(choices.map((x, j) => (j === i ? e.target.value : x)))}
                    />
                    <button
                      title="보기의 첫 수식을 고칩니다. 수식이 없으면 끝에 새 수식을 넣습니다"
                      onClick={() => {
                        const at = findMathAt(c, c.indexOf('\\('))
                        const put = (tex: string) => (at ? c.slice(0, at.from) + `\\(${tex}\\)` + c.slice(at.to) : `${c}\\(${tex}\\)`)
                        setMath({
                          tex: at?.tex ?? '',
                          apply: (tex) => tex && setChoices((cs) => cs.map((x, j) => (j === i ? put(tex) : x))),
                        })
                      }}
                    >
                      수식
                    </button>
                    <button onClick={() => setChoices(choices.filter((_, j) => j !== i))}>빼기</button>
                  </div>
                ))}
                {choices.length < 5 && <button onClick={() => setChoices([...choices, ''])}>보기 더하기</button>}
              </div>
            )}

            <div className="row answer-line">
              <strong>정답</strong>
              {type === 'CHOICE' ? (
                CIRCLED.slice(0, Math.max(choices.length, 1)).map((c) => (
                  <button
                    key={c}
                    className={!answerLater && answer.includes(c) ? 'answer active' : 'answer'}
                    onClick={() => choiceAnswerToggle(c)}
                  >
                    {c}
                  </button>
                ))
              ) : (
                <input
                  className="grow"
                  value={answer}
                  placeholder="하위 문항은 (1) 27개 (2) 35개처럼"
                  onChange={(e) => {
                    setAnswer(e.target.value)
                    setAnswerLater(false)
                  }}
                />
              )}
              <label>
                <input type="checkbox" checked={answerLater} onChange={(e) => setAnswerLater(e.target.checked)} />
                나중에 입력
              </label>
            </div>

            <label className="stack">
              <span>
                해설 요약 <span className="badge">AI가 씀</span>
              </span>
              <textarea rows={3} value={summary} onChange={(e) => setSummary(e.target.value)} />
            </label>
            {type === 'ESSAY' && (
              <label className="stack">
                채점 기준
                <textarea rows={3} value={rubric} onChange={(e) => setRubric(e.target.value)} />
              </label>
            )}

            <strong>미리보기</strong>
            <div className="sheet-column edit-preview">
              <div className="rendered" dangerouslySetInnerHTML={render(body)} />
              {type === 'CHOICE' && (
                <ol className="choices">
                  {choices.map((c, i) => (
                    <li key={i}>
                      <span className="circled">{CIRCLED[i]}</span>
                      <div className="rendered" dangerouslySetInnerHTML={render(c)} />
                    </li>
                  ))}
                </ol>
              )}
              {summary.trim() && (
                <div className="summary-line">
                  <strong>해설 요약(AI)</strong>
                  <div className="rendered" dangerouslySetInnerHTML={render(summary)} />
                </div>
              )}
            </div>

            {problem.qualityReasons.length > 0 && <p className="warning-inline">확인 필요: {problem.qualityReasons.join(' · ')}</p>}
            {message && <div className="warning-inline">{message}</div>}
            {error && <div className="error">{error}</div>}
            <div className="row">
              <button className={problem.qualityStatus === 'CHECK' ? '' : 'primary'} disabled={saving} onClick={() => save()}>
                {saving ? '저장 중…' : '저장'}
              </button>
              {problem.qualityStatus === 'CHECK' && (
                <button className="primary" disabled={saving} onClick={() => save(true)} title="저장하고 확인 필요 표시를 지웁니다. 사유를 모두 확인했을 때 누르세요">
                  저장하고 이상 없음
                </button>
              )}
              {hasNext && (
                <label>
                  <input type="checkbox" checked={goNext} onChange={(e) => setGoNext(e.target.checked)} /> 저장한 뒤 다음 문제로
                </label>
              )}
              <button onClick={onClose}>취소</button>
            </div>
          </section>
        </div>
      </div>
      {math && (
        <MathEditDialog
          tex={math.tex}
          onSave={(tex) => {
            math.apply(tex)
            setMath(null)
          }}
          onClose={() => setMath(null)}
        />
      )}
    </div>
  )
}
