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

/** 자주 쓰는 수식 단추(11-07 사용자 의견: 분수 고치기가 어려움). #@는 고른 부분, #?는 빈칸 */
export const MATH_BUTTONS: { label: string; latex: string; title: string }[] = [
  { label: '분수', latex: String.raw`\frac{#@}{#?}`, title: '분수(고른 부분이 분자). 키보드 / 로도 됩니다' },
  { label: 'x²', latex: '#@^{#?}', title: '제곱·지수' },
  { label: '√', latex: String.raw`\sqrt{#@}`, title: '루트' },
  { label: '°', latex: String.raw`^{\circ}`, title: '각도 기호' },
  { label: '×', latex: String.raw`\times`, title: '곱하기' },
  { label: '÷', latex: String.raw`\div`, title: '나누기' },
  { label: 'π', latex: String.raw`\pi`, title: '원주율' },
  { label: '∠', latex: String.raw`\angle`, title: '각' },
  { label: '△', latex: String.raw`\triangle`, title: '삼각형' },
  { label: 'AB̅', latex: String.raw`\overline{#@}`, title: '선분(글자 위 줄)' },
  { label: 'AB⌒', latex: String.raw`\overparen{#@}`, title: '호(글자 위 둥근 표시)' },
  { label: '□', latex: String.raw`\square`, title: '네모 빈칸' },
  { label: '≤', latex: String.raw`\le`, title: '작거나 같다' },
  { label: '≥', latex: String.raw`\ge`, title: '크거나 같다' },
]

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
    mf.mathVirtualKeyboardPolicy = 'manual'
    mf.style.width = '100%'
    mf.style.fontSize = '24px'
    // 설정(macros)은 화면에 붙인 뒤에만 읽고 쓸 수 있다(붙이기 전에 읽으면 오류로 화면 전체가 멈춤, 11-07 캡처로 발견)
    host.current!.appendChild(mf)
    // 호 기호: 화면 수식 편집기가 모르는 명령이라 같은 모양으로 보여 주고, 결과 글에는 원래 명령을 남긴다
    try {
      mf.macros = { ...mf.macros, overparen: { args: 1, def: String.raw`\overgroup{#1}`, expand: false, captureSelection: false } }
    } catch {
      // 호 기호를 못 그려도 수식 고치기는 계속 쓸 수 있게 한다
    }
    mf.value = tex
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
        <div className="row math-buttons">
          {MATH_BUTTONS.map((b) => (
            <button
              key={b.label}
              title={b.title}
              onMouseDown={(e) => e.preventDefault()}
              onClick={() => {
                field.current?.insert(b.latex, { selectionMode: 'placeholder', focus: true })
              }}
            >
              {b.label}
            </button>
          ))}
        </div>
        <div ref={host} className="math-field-host" />
        <p className="help">
          고칠 부분을 마우스로 고른 뒤 단추를 누르면 그 부분이 분수의 분자·루트 안 등으로 들어갑니다. 빈칸은 Tab으로 옮겨 다닙니다.
          다 고쳤으면 ‘적용’(Ctrl+Enter).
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
