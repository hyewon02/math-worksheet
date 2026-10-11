import { useEffect, useRef, useState } from 'react'
import { ApiError, api } from '../../api/client'
import type { AttachedFigure, FigureRecipe, FigureResult, FigureStroke } from '../../api/types'

interface Props {
  problemId: number
  figure: AttachedFigure
  version: number
  onSaved: (r: FigureResult) => void
  onClose: () => void
}

const BRUSHES = [
  { width: 8, label: '가늘게' },
  { width: 18, label: '보통' },
  { width: 36, label: '굵게' },
]

const EMPTY: FigureRecipe = { cleanup: false, rotate: 0, erase: [] }

/**
 * 그림 손질(설계서 9장): 흑백 정리, 회전(90도·조금씩), 지우개. 처음 그림은 그대로 남고, 서버가 손질 내용으로 새 그림을 만든다.
 * 고칠 때마다 서버가 그린 미리보기를 보여준다. 지우개 좌표는 미리보기 그림의 픽셀이다.
 */
export default function FigureEditDialog(p: Props) {
  const [recipe, setRecipe] = useState<FigureRecipe>(p.figure.recipe ?? EMPTY)
  const [preview, setPreview] = useState<string | null>(null)
  const [erasing, setErasing] = useState(false)
  const [brush, setBrush] = useState(BRUSHES[1].width)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const img = useRef<HTMLImageElement>(null)
  const canvas = useRef<HTMLCanvasElement>(null)
  const stroke = useRef<FigureStroke | null>(null)

  // 손질 내용이 바뀌면 잠시 뒤 서버 미리보기를 받는다
  useEffect(() => {
    let cancelled = false
    const t = setTimeout(async () => {
      try {
        const res = await fetch(`/api/review/problems/${p.problemId}/figures/${p.figure.marker}/preview`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(recipe),
        })
        if (!res.ok) throw new Error('미리보기를 만들지 못했습니다.')
        const url = URL.createObjectURL(await res.blob())
        if (!cancelled) {
          setPreview((old) => {
            if (old) URL.revokeObjectURL(old)
            return url
          })
        }
      } catch (e) {
        if (!cancelled) setError((e as Error).message)
      }
    }, 250)
    return () => {
      cancelled = true
      clearTimeout(t)
    }
  }, [recipe, p.problemId, p.figure.marker])

  // 새 미리보기가 오면 그리던 자국은 지운다(미리보기에 반영되어 있음)
  const clearCanvas = () => {
    const c = canvas.current
    const i = img.current
    if (!c || !i) return
    c.width = i.naturalWidth
    c.height = i.naturalHeight
    c.getContext('2d')?.clearRect(0, 0, c.width, c.height)
  }

  const toImage = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const c = canvas.current!
    const r = c.getBoundingClientRect()
    return [Math.round(((e.clientX - r.left) * c.width) / r.width), Math.round(((e.clientY - r.top) * c.height) / r.height)] as [
      number,
      number,
    ]
  }

  const drawTo = (pt: [number, number]) => {
    const ctx = canvas.current?.getContext('2d')
    const s = stroke.current
    if (!ctx || !s) return
    const last = s.points[s.points.length - 1]
    ctx.strokeStyle = 'rgba(255,255,255,0.95)'
    ctx.lineCap = 'round'
    ctx.lineJoin = 'round'
    ctx.lineWidth = s.width
    ctx.beginPath()
    ctx.moveTo(last[0], last[1])
    ctx.lineTo(pt[0], pt[1])
    ctx.stroke()
    s.points.push(pt)
  }

  /** 회전을 바꾸면 그림 좌표가 달라져 지운 자국이 어긋난다. 지운 자국이 있으면 먼저 묻는다 */
  const rotateTo = (deg: number) => {
    if (recipe.erase.length > 0 && !window.confirm('회전을 바꾸면 지우개로 지운 자국이 어긋나서 지운 것을 되돌립니다. 계속할까요?')) return
    setRecipe({ ...recipe, rotate: Math.round(deg * 2) / 2, erase: [] })
  }

  const quarter = Math.round(recipe.rotate / 90) * 90
  const fine = recipe.rotate - quarter

  const save = async () => {
    setBusy(true)
    try {
      const empty = !recipe.cleanup && recipe.rotate % 360 === 0 && recipe.erase.length === 0
      const r = await api.put<FigureResult>(`/api/review/problems/${p.problemId}/figures/${p.figure.marker}/edit`, {
        version: p.version,
        recipe: empty ? null : recipe,
      })
      p.onSaved(r)
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="dialog-backdrop" onClick={p.onClose}>
      <div className="dialog wide figure-edit" onClick={(e) => e.stopPropagation()}>
        <h2>그림 손질 — {p.figure.marker}</h2>
        <div className="figure-edit-body">
          <div className="figure-stage">
            {preview && <img ref={img} src={preview} alt="손질 미리보기" onLoad={clearCanvas} />}
            <canvas
              ref={canvas}
              className={erasing ? 'erasing' : ''}
              onPointerDown={(e) => {
                if (!erasing) return
                e.currentTarget.setPointerCapture(e.pointerId)
                stroke.current = { width: brush, points: [toImage(e)] }
                drawTo(toImage(e))
              }}
              onPointerMove={(e) => erasing && stroke.current && drawTo(toImage(e))}
              onPointerUp={() => {
                const s = stroke.current
                stroke.current = null
                if (s && s.points.length > 0) setRecipe((r) => ({ ...r, erase: [...r.erase, s] }))
              }}
            />
          </div>
          <div className="figure-tools">
            <label className="check">
              <input type="checkbox" checked={recipe.cleanup} onChange={(e) => setRecipe({ ...recipe, cleanup: e.target.checked })} />
              흑백 정리(회색 배경을 하얗게, 선을 진하게)
            </label>
            <div className="label">돌리기</div>
            <div className="row">
              <button onClick={() => rotateTo(recipe.rotate - 90)}>⟲ 왼쪽으로 90°</button>
              <button onClick={() => rotateTo(recipe.rotate + 90)}>⟳ 오른쪽으로 90°</button>
            </div>
            <label>
              기울기 바로잡기 {fine > 0 ? '+' : ''}
              {fine}°
              <input type="range" min={-15} max={15} step={0.5} value={fine} onChange={(e) => rotateTo(quarter + Number(e.target.value))} />
            </label>
            <div className="label">지우개(보조선·메모·풀이 흔적)</div>
            <div className="row">
              <button className={erasing ? 'primary' : ''} onClick={() => setErasing(!erasing)}>
                {erasing ? '지우개 끄기' : '지우개 켜기'}
              </button>
              <select value={brush} onChange={(e) => setBrush(Number(e.target.value))}>
                {BRUSHES.map((b) => (
                  <option key={b.width} value={b.width}>
                    붓 {b.label}
                  </option>
                ))}
              </select>
              <button disabled={recipe.erase.length === 0} onClick={() => setRecipe({ ...recipe, erase: recipe.erase.slice(0, -1) })}>
                한 번 되돌리기
              </button>
            </div>
            {erasing && <p className="help">그림 위를 끌어 지웁니다. 그림 속 점 이름·눈금은 지우지 마세요.</p>}
            <button onClick={() => setRecipe(EMPTY)}>처음 그림으로</button>
            {error && <div className="error">{error}</div>}
            <div className="row">
              <button className="primary" onClick={save} disabled={busy}>
                저장
              </button>
              <button onClick={p.onClose}>취소</button>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}
