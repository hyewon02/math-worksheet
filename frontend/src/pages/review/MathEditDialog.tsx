import { useEffect, useRef } from 'react'
import { MathfieldElement } from 'mathlive'
import 'mathlive/fonts.css'

// 글꼴은 CSS로 넣고(번들 경로 문제 방지), 효과음은 쓰지 않는다
MathfieldElement.fontsDirectory = null
MathfieldElement.soundsDirectory = null

/** 화면 수식 키보드는 창(window)에 하나 떠 있어서 편집 창을 닫아도 남는다. 닫을 때 함께 내린다 */
function hideKeyboard() {
  const keyboard = (window as unknown as { mathVirtualKeyboard?: { hide: (o?: { animate?: boolean }) => void } }).mathVirtualKeyboard
  keyboard?.hide({ animate: false })
}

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
    return () => {
      hideKeyboard()
      mf.remove()
    }
  }, [tex])

  const save = () => {
    hideKeyboard()
    onSave(field.current?.value ?? tex)
  }
  const close = () => {
    hideKeyboard()
    onClose()
  }

  return (
    <div className="dialog-backdrop" onClick={close}>
      <div
        className="dialog"
        onClick={(e) => e.stopPropagation()}
        onKeyDown={(e) => {
          if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) save()
          if (e.key === 'Escape') close()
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
          <button onClick={close}>취소</button>
        </div>
      </div>
    </div>
  )
}
