import { useEffect, useRef } from 'react'
import { MathfieldElement } from 'mathlive'
import 'mathlive/fonts.css'

// 글꼴은 CSS로 넣고(번들 경로 문제 방지), 효과음은 쓰지 않는다
MathfieldElement.fontsDirectory = null
MathfieldElement.soundsDirectory = null

interface Props {
  tex: string
  onSave: (tex: string) => void
  onClose: () => void
}

/**
 * 수식 고치기(설계서 7장: 미리보기에서 수식을 클릭하면 MathLive 팝업). 선생님은 LaTeX를 몰라도 분수·루트 버튼으로 고친다.
 * 고친 결과는 LaTeX로 본문의 그 수식 자리에 들어간다.
 */
export default function MathEditDialog({ tex, onSave, onClose }: Props) {
  const host = useRef<HTMLDivElement>(null)
  const field = useRef<MathfieldElement | null>(null)

  useEffect(() => {
    const mf = new MathfieldElement()
    mf.value = tex
    mf.mathVirtualKeyboardPolicy = 'manual'
    mf.style.width = '100%'
    mf.style.fontSize = '24px'
    host.current!.appendChild(mf)
    field.current = mf
    setTimeout(() => mf.focus(), 0)
    return () => mf.remove()
  }, [tex])

  const save = () => onSave(field.current?.value ?? tex)

  return (
    <div className="dialog-backdrop" onClick={onClose}>
      <div
        className="dialog"
        onClick={(e) => e.stopPropagation()}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) save()
          if (e.key === 'Escape') onClose()
        }}
      >
        <h2>수식 고치기</h2>
        <div ref={host} className="math-field-host" />
        <p className="help">
          키보드 버튼(⌨)을 누르면 분수·루트·지수 버튼이 나옵니다. 다 고쳤으면 ‘적용’(Ctrl+Enter).
        </p>
        <div className="row">
          <button className="primary" onClick={save}>
            적용
          </button>
          <button onClick={() => field.current?.executeCommand('toggleVirtualKeyboard')}>⌨ 수식 키보드</button>
          <button onClick={onClose}>취소</button>
        </div>
      </div>
    </div>
  )
}
