import { useMemo, useRef, useState } from 'react'
import { api, ApiError } from '../../api/client'
import type { EditResult, FigureView, ProblemType, ProblemView } from '../../api/types'
import { nextSubMarker } from '../../pages/bank/bank'
import { renderMarkdown } from '../../preview/render'
import MarkdownEditor, { type EditorHandle, findMathAt } from './MarkdownEditor'
import MathEditDialog from './MathEditDialog'
import { answerForDisplay, textToTex } from './mathText'

const CIRCLED = ['①', '②', '③', '④', '⑤']
/** 단추 설명 창 너비(px) */
const TIP_WIDTH = 300
const TYPE_LABEL: Record<ProblemType, string> = { CHOICE: '객관식', SHORT: '단답형', ESSAY: '서술형' }

interface Props {
  problem: ProblemView
  onSaved: (result: EditResult) => void
  onClose: () => void
  /** 자세히 보기에서 열었을 때: 저장 뒤 다음 문제로 넘어갈 수 있다 */
  hasNext?: boolean
  onSavedNext?: () => void
  /** 문제 나누기 뒤: 앞 문제 id와 새로 생긴 뒤 문제 id(화면이 바로 고치고 뒤 문제를 다음에 넣는다) */
  onSplit?: (firstId: number, secondId: number) => void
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
export default function ProblemEditDialog({ problem, onSaved, onClose, hasNext = false, onSavedNext, onSplit }: Props) {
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
  const answerInput = useRef<HTMLInputElement>(null)

  /** 정답 칸: 고른 글이 있으면 그 글을 수식으로, 없으면 끝에 새 수식 */
  const editAnswerMath = () => {
    const el = answerInput.current
    const from = el?.selectionStart ?? answer.length
    const to = el?.selectionEnd ?? answer.length
    const picked = answer.slice(from, to)
    setMath({
      tex: picked ? textToTex(picked) : '',
      apply: (tex) => {
        if (!tex) return
        setAnswer(answer.slice(0, from) + `\\(${tex}\\)` + answer.slice(to))
        setAnswerLater(false)
      },
    })
  }

  // 그림 크기는 단추를 누르면 바로 저장되므로 화면에서도 바로 바꿔 그린다
  const [figs, setFigs] = useState<FigureView[]>(problem.figures)
  const figures = useMemo(() => [...figs, ...(problem.group?.figures ?? [])], [figs, problem])

  /** 그림 크기(11-08): 단 너비의 % 또는 원래 인쇄 크기. 서버에 바로 저장하고 시험지 화면에도 알린다 */
  const resizeFigure = async (marker: string, size: number | 'original') => {
    setError(null)
    try {
      const r = await api.patch<{ version: number }>(
        `/api/problems/${problem.id}/figures/${marker}`,
        size === 'original' ? { version, original: true } : { version, displayWidth: size },
      )
      setVersion(r.version)
      setFigs((fs) =>
        fs.map((f) =>
          f.marker !== marker ? f : size === 'original' ? { ...f, widthCm: f.originalWidthCm ?? f.widthCm } : { ...f, displayWidth: size, widthCm: null },
        ),
      )
      const fresh = await api.get<ProblemView>(`/api/problems/${problem.id}`)
      onSaved({ problem: fresh, failedMath, warning: null })
    } catch (e) {
      const err = e as ApiError
      setError(err.status === 409 ? '그 사이 다른 곳에서 이 문제를 고쳤습니다. 창을 닫고 다시 열어 주세요.' : err.message)
    }
  }
  const sizeLabel = (f: FigureView) =>
    f.widthCm != null ? `지금 ${f.widthCm.toFixed(1)}cm${f.originalWidthCm != null && Math.abs(f.widthCm - f.originalWidthCm) < 0.05 ? '(원본)' : ''}` : `지금 단 너비의 ${f.displayWidth}%`
  const render = (text: string) => ({
    __html: renderMarkdown(text, { figure: (m) => figures.find((f) => f.marker === m), failedMath }),
  })

  const [sourceTab, setSourceTab] = useState<'problem' | 'answer'>('problem')

  /**
   * 단추 설명 창(data-tip). 칸 안에 그리면 스크롤 칸 가장자리에서 잘려서(11-08 캡처) 화면 기준으로 띄우고
   * 화면 밖으로 나가지 않게 안쪽으로 밀어 넣는다
   */
  const [tip, setTip] = useState<{ text: string; left: number; top: number } | null>(null)
  const showTip = (e: React.MouseEvent) => {
    const el = (e.target as HTMLElement).closest('[data-tip]') as HTMLElement | null
    if (!el) {
      setTip(null)
      return
    }
    const r = el.getBoundingClientRect()
    const width = Math.min(TIP_WIDTH, window.innerWidth - 16)
    const left = Math.max(8, Math.min(r.left + r.width / 2 - width / 2, window.innerWidth - width - 8))
    setTip({ text: el.dataset.tip ?? '', left, top: r.bottom + 6 })
  }

  /** 미리보기에서 누른 수식을 수식 창으로 고친다(보이는 모양을 눌러 고치기). 위치는 렌더링이 남긴 원문 자리 */
  const editClickedMath = (e: React.MouseEvent, text: string, apply: (next: string) => void) => {
    const el = (e.target as HTMLElement).closest('[data-start]') as HTMLElement | null
    if (!el) return
    const at = findMathAt(text, Number(el.dataset.start) + 2)
    if (!at) return
    setMath({ tex: at.tex, apply: (tex) => apply(text.slice(0, at.from) + `\\(${tex}\\)` + text.slice(at.to)) })
  }

  const editBodyMath = () => {
    const at = editor.current?.mathAtCursor()
    const sel = editor.current?.selection()
    if (at) {
      setMath({ tex: at.tex, apply: (tex) => editor.current?.replaceRange(at.from, at.to, `\\(${tex}\\)`) })
    } else if (sel) {
      // 글로 깨진 수식(예: "180° × (□)")을 골라 수식으로 바꾼다
      setMath({ tex: textToTex(sel.text), apply: (tex) => tex && editor.current?.replaceRange(sel.from, sel.to, `\\(${tex}\\)`) })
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
    if (body.slice(0, at).trim() === '' || body.slice(at).trim() === '') {
      setError('나눌 자리를 먼저 알려 주세요: 본문에서 뒤 문제가 시작하는 글자 바로 앞을 마우스로 누른 뒤 ‘여기서 나누기’를 누르세요.')
      return
    }
    if (!window.confirm('커서 자리에서 두 문제로 나눌까요? 뒤 문제는 정답이 비어 있어 확인 필요로 표시됩니다.')) return
    setSaving(true)
    try {
      const r = await api.post<{ id: number }>(`/api/problems/${problem.id}/split`, { version, first: body.slice(0, at), second: body.slice(at) })
      onSplit?.(problem.id, r.id)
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
        // 화면에는 "이상 없음"까지 끝난 상태를 넘긴다(전에는 저장 직후 상태라 노란 표시가 남았음)
        const fresh = await api.get<ProblemView>(`/api/problems/${problem.id}`)
        setVersion(fresh.version)
        onSaved({ ...result, problem: fresh })
      } else {
        onSaved(result)
      }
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
      <div
        className="dialog edit-dialog"
        onKeyDown={(e) => e.key === 'Escape' && !math && onClose()}
        onMouseOver={showTip}
        onMouseLeave={() => setTip(null)}
        onScroll={() => setTip(null)}
        onClick={() => setTip(null)}
      >
        {tip && (
          <div className="tip-pop" role="tooltip" style={{ left: tip.left, top: tip.top, width: Math.min(TIP_WIDTH, window.innerWidth - 16) }}>
            {tip.text}
          </div>
        )}
        <div className="row">
          <h2 className="grow">문제 고치기</h2>
          <button onClick={onClose}>닫기</button>
        </div>
        <div className="edit-columns">
          <section className="edit-source">
            {(problem.answerSource || problem.explanationSource) && (
              <div className="row source-tabs">
                <button className={sourceTab === 'problem' ? 'primary' : ''} onClick={() => setSourceTab('problem')}>
                  원본 문제
                </button>
                <button className={sourceTab === 'answer' ? 'primary' : ''} onClick={() => setSourceTab('answer')}>
                  정답지
                </button>
              </div>
            )}
            {sourceTab === 'answer' ? (
              <>
                {problem.explanationSource && (
                  <div className="answer-source">
                    <p className="help">정답지에서 이 문제에 짝지은 풀이(원문)</p>
                    <div className="rendered" dangerouslySetInnerHTML={render(problem.explanationSource)} />
                  </div>
                )}
                {problem.answerSource ? (
                  <>
                    <p className="help">정답지 파일 {problem.answerSource.filePage}쪽</p>
                    <img src={problem.answerSource.imageUrl} alt="정답지 쪽" />
                  </>
                ) : (
                  <p className="help">정답지 쪽 위치가 없습니다(이 기능 전에 등록한 책). 책을 다시 등록하면 나옵니다.</p>
                )}
              </>
            ) : problem.source ? (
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
            {problem.qualityReasons.length > 0 && <p className="warning-inline">확인 필요: {problem.qualityReasons.join(' · ')}</p>}
            <div className="edit-box">
            <div className="box-title">
              고치는 곳 <span className="help">글자·정답을 여기서 고칩니다</span>
            </div>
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
              <button onClick={() => editor.current?.insertAtCursor('□')} data-tip="본문에서 커서가 있는 자리에 네모 빈칸(□)을 넣습니다.">
                □ 빈칸
              </button>
              <button onClick={() => editor.current?.insertAtCursor(`\n${nextSubMarker(body)}`)} data-tip="다음 줄에 다음 소문항 번호((1), (2) …)를 넣습니다.">
                소문항
              </button>
              <button onClick={() => editor.current?.insertAtCursor(TABLE_TEMPLATE)} data-tip="커서 자리에 표 틀을 넣습니다. 넣은 뒤 '제목', '내용' 글자를 바꿔 쓰세요.">
                표
              </button>
              <button
                disabled={saving}
                onClick={split}
                data-tip="두 문제가 하나로 붙어 있을 때 씁니다. ① 본문에서 뒤 문제가 시작하는 글자 바로 앞을 마우스로 누르고 ② 이 단추를 누르면, 그 자리에서 두 문제로 나뉩니다. 뒤 문제는 시험지의 바로 다음 번호로 들어갑니다."
              >
                여기서 나누기
              </button>
              <button
                onClick={editBodyMath}
                data-tip="커서가 수식 안에 있으면 그 수식을 고칩니다. 깨진 글(예: 분수)을 마우스로 고른 뒤 누르면 그 글을 수식으로 바꿉니다. 아무것도 고르지 않으면 커서 자리에 새 수식을 넣습니다."
              >
                수식 고치기·넣기
              </button>
            </div>
            <p className="help tip-hint">단추에 마우스를 올리면 무엇을 하는지 설명이 나옵니다.</p>
            <MarkdownEditor ref={editor} value={body} onChange={setBody} minHeight={120} />

            {figs.length > 0 && (
              <div className="figure-sizes">
                <strong>그림 크기</strong> <span className="help">누르면 바로 저장됩니다</span>
                {figs.map((f, i) => (
                  <div key={f.marker} className="row figure-size-row">
                    <img src={f.url} alt={`그림 ${i + 1}`} />
                    <span className="help grow">
                      그림 {i + 1} · {sizeLabel(f)}
                    </span>
                    {[30, 50, 80, 100].map((w) => (
                      <button
                        key={w}
                        className={f.widthCm == null && f.displayWidth === w ? 'active' : ''}
                        disabled={saving}
                        onClick={() => resizeFigure(f.marker, w)}
                        data-tip={`단 너비의 ${w}%`}
                      >
                        {w}%
                      </button>
                    ))}
                    <button
                      disabled={saving || f.originalWidthCm == null}
                      className={f.originalWidthCm != null && f.widthCm != null && Math.abs(f.widthCm - f.originalWidthCm) < 0.05 ? 'active' : ''}
                      onClick={() => resizeFigure(f.marker, 'original')}
                      data-tip={f.originalWidthCm != null ? `책에 인쇄된 크기 ${f.originalWidthCm.toFixed(1)}cm` : '원래 크기를 모르는 그림입니다'}
                    >
                      원본 크기
                    </button>
                  </div>
                ))}
              </div>
            )}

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
                      data-tip="보기의 첫 수식을 고칩니다. 수식이 없으면 끝에 새 수식을 넣습니다"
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
                  ref={answerInput}
                  placeholder="하위 문항은 (1) 27개 (2) 35개처럼"
                  onChange={(e) => {
                    setAnswer(e.target.value)
                    setAnswerLater(false)
                  }}
                />
              )}
              {type !== 'CHOICE' && (
                <button
                  data-tip="정답에 수식을 넣습니다. 칸에서 글을 고르고 누르면 그 글을 수식으로 바꿉니다"
                  onClick={editAnswerMath}
                >
                  수식 넣기
                </button>
              )}
              <label>
                <input type="checkbox" checked={answerLater} onChange={(e) => setAnswerLater(e.target.checked)} />
                나중에 입력
              </label>
            </div>
            {problem.figureAnswer && !answer.trim() && (
              <p className="help">
                정답이 그림인 문제입니다. 정답을 비워 두면 답지에 ‘그림으로 답하는 문제: 정답지 해설 참고’로 나갑니다. 필요하면 정답을 글로 적으세요.
              </p>
            )}
            {type !== 'CHOICE' && answer.trim() && (
              <div className="answer-shown">
                <span className="help">정답 모양(수식을 누르면 고칩니다):</span>{' '}
                <span
                  className="rendered"
                  onClick={(e) => {
                    const shown = answerForDisplay(answer)
                    editClickedMath(e, shown, (next) => {
                      setAnswer(next)
                      setAnswerLater(false)
                    })
                  }}
                  dangerouslySetInnerHTML={render(answerForDisplay(answer))}
                />
              </div>
            )}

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

            </div>

            <div className="print-box">
            <div className="box-title">
              인쇄 미리보기 <span className="help">Word에 이렇게 나옵니다. 수식을 누르면 고칠 수 있습니다</span>
            </div>
            <div className="sheet-column edit-preview">
              <div className="rendered clickable-math" onClick={(e) => editClickedMath(e, body, setBody)} dangerouslySetInnerHTML={render(body)} />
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
            </div>

            {message && <div className="warning-inline">{message}</div>}
            {error && <div className="error">{error}</div>}
            <div className="row">
              <button className={problem.qualityStatus === 'CHECK' ? '' : 'primary'} disabled={saving} onClick={() => save()}>
                {saving ? '저장 중…' : '저장'}
              </button>
              {problem.qualityStatus === 'CHECK' && (
                <button className="primary" disabled={saving} onClick={() => save(true)} data-tip="저장하고 확인 필요 표시를 지웁니다. 사유를 모두 확인했을 때 누르세요">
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
