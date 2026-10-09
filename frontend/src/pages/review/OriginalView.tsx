import { useRef, useState } from 'react'
import type { Box, LineHint, RegionView } from '../../api/types'

interface Props {
  regions: RegionView[]
  figureHints: LineHint[]
  lowConfidence: LineHint[]
  /** 그림 영역 지정 중이면 true. 사진 위를 끌어 영역을 고른다 */
  cropping: boolean
  onCrop: (imageId: number, box: Box) => void
}

/**
 * 원본 사진(설계서 7장: 문제별 단계에서는 해당 문제 영역만 강조하고 나머지는 흐리게).
 * 공통 지문 영역은 점선, 그림 추천 영역은 점선 상자(누르면 그 영역으로 그림 넣기), 신뢰도 낮은 줄은 밑줄.
 * 사진 여러 장에 걸친 문제는 사진마다 하나씩 보여준다.
 */
export default function OriginalView(p: Props) {
  const images = [...new Map(p.regions.map((r) => [r.imageId, r])).values()]
  if (images.length === 0) return <p className="help">원본 사진 영역이 없는 문제입니다.</p>
  return (
    <div className="original">
      {images.map((img) => (
        <Photo
          key={img.imageId}
          image={img}
          regions={p.regions.filter((r) => r.imageId === img.imageId)}
          hints={p.figureHints.filter((h) => h.imageId === img.imageId)}
          low={p.lowConfidence.filter((h) => h.imageId === img.imageId)}
          cropping={p.cropping}
          onCrop={(b) => p.onCrop(img.imageId, b)}
        />
      ))}
    </div>
  )
}

function Photo(p: {
  image: RegionView
  regions: RegionView[]
  hints: LineHint[]
  low: LineHint[]
  cropping: boolean
  onCrop: (b: Box) => void
}) {
  const svg = useRef<SVGSVGElement>(null)
  const [drag, setDrag] = useState<{ from: { x: number; y: number }; box: Box } | null>(null)
  const w = p.image.imageWidth ?? 1000
  const h = p.image.imageHeight ?? 1400
  // 문제 영역 둘레만 보이도록 잘라 보여준다(여백 조금)
  const pad = Math.round(w * 0.03)
  const minX = Math.max(0, Math.min(...p.regions.map((r) => r.box.x)) - pad)
  const minY = Math.max(0, Math.min(...p.regions.map((r) => r.box.y)) - pad)
  const maxX = Math.min(w, Math.max(...p.regions.map((r) => r.box.x + r.box.width)) + pad)
  const maxY = Math.min(h, Math.max(...p.regions.map((r) => r.box.y + r.box.height)) + pad)
  const [whole, setWhole] = useState(false)
  const vb = whole ? `0 0 ${w} ${h}` : `${minX} ${minY} ${maxX - minX} ${maxY - minY}`

  const point = (e: React.PointerEvent) => {
    const el = svg.current!
    const pt = el.createSVGPoint()
    pt.x = e.clientX
    pt.y = e.clientY
    const r = pt.matrixTransform(el.getScreenCTM()!.inverse())
    return { x: Math.round(r.x), y: Math.round(r.y) }
  }

  return (
    <div className="photo">
      <svg
        ref={svg}
        viewBox={vb}
        className={p.cropping ? 'photo-svg cropping' : 'photo-svg'}
        onPointerDown={(e) => {
          if (!p.cropping) return
          svg.current!.setPointerCapture(e.pointerId)
          const at = point(e)
          setDrag({ from: at, box: { ...at, width: 0, height: 0 } })
        }}
        onPointerMove={(e) => {
          if (!drag) return
          const at = point(e)
          setDrag({
            ...drag,
            box: {
              x: Math.min(at.x, drag.from.x),
              y: Math.min(at.y, drag.from.y),
              width: Math.abs(at.x - drag.from.x),
              height: Math.abs(at.y - drag.from.y),
            },
          })
        }}
        onPointerUp={() => {
          if (drag && drag.box.width > 8 && drag.box.height > 8) p.onCrop(drag.box)
          setDrag(null)
        }}
      >
        <defs>
          <mask id={`focus-${p.image.imageId}`}>
            <rect x={0} y={0} width={w} height={h} fill="white" />
            {p.regions.map((r, i) => (
              <rect key={i} {...r.box} fill="black" />
            ))}
          </mask>
        </defs>
        <image href={p.image.imageUrl} x={0} y={0} width={w} height={h} />
        {/* 문제 영역 밖은 흐리게 */}
        <rect x={0} y={0} width={w} height={h} fill="#fff" fillOpacity={0.6} mask={`url(#focus-${p.image.imageId})`} pointerEvents="none" />
        {p.regions.map((r, i) => (
          <rect
            key={i}
            {...r.box}
            fill="none"
            stroke={r.groupStem ? '#8250df' : '#0969da'}
            strokeWidth={3}
            strokeDasharray={r.groupStem ? '12 8' : undefined}
            pointerEvents="none"
          />
        ))}
        {p.low.map((l, i) => (
          <line key={i} x1={l.box.x} x2={l.box.x + l.box.width} y1={l.box.y + l.box.height + 3} y2={l.box.y + l.box.height + 3} stroke="#cf222e" strokeWidth={3} strokeDasharray="6 3">
            <title>확신이 낮은 줄: {l.text}</title>
          </line>
        ))}
        {p.hints.map((f, i) => (
          <rect
            key={i}
            {...f.box}
            fill="#bf8700"
            fillOpacity={0.08}
            stroke="#bf8700"
            strokeWidth={3}
            strokeDasharray="10 6"
            style={{ cursor: 'pointer' }}
            onPointerDown={(e) => {
              e.stopPropagation()
              p.onCrop(f.box)
            }}
          >
            <title>그림 추천 영역 — 누르면 이 영역을 그림으로 넣습니다</title>
          </rect>
        ))}
        {drag && <rect {...drag.box} fill="#0969da" fillOpacity={0.1} stroke="#0969da" strokeWidth={3} />}
      </svg>
      <button className="link" onClick={() => setWhole(!whole)}>
        {whole ? '문제 부분만 보기' : '사진 전체 보기'}
      </button>
    </div>
  )
}
