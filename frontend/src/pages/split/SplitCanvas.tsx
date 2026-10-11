import { useRef, useState } from 'react'
import type { Box, DraftItem, ImageSplit } from '../../api/types'

export const COLORS = ['#0969da', '#cf222e', '#1a7f37', '#8250df', '#bf8700', '#0a7ea4', '#bc4c00', '#6e7781']
/** 화면 안내에 쓰는 색 이름(COLORS와 같은 순서) */
export const COLOR_NAMES = ['파란', '빨간', '초록', '보라', '노란', '청록', '주황', '회색']

type Drag =
  | { mode: 'move' | 'resize'; key: string; region: number; from: { x: number; y: number }; orig: Box }
  | { mode: 'create'; from: { x: number; y: number }; box: Box }

export interface CanvasProps {
  image: ImageSplit
  items: DraftItem[]
  selectedKey: string | null
  /** 편집 칸의 "영역 n 지우기"에 마우스를 올린 영역. 사진에서 깜빡여 어느 영역인지 보여준다 */
  highlight?: { key: string; region: number } | null
  drawing: boolean
  onSelect: (key: string | null) => void
  /** 영역 하나를 옮기거나 크기를 바꿈 */
  onChangeRegion: (key: string, region: number, box: Box) => void
  /** 새 사각형을 그림 */
  onCreate: (box: Box) => void
}

const MIN_SIZE = 12

/**
 * 사진 위 나누기 영역. 좌표는 사진 픽셀(viewBox)이라 화면 크기와 상관없이 맞는다.
 * 사각형을 끌면 옮기고, 오른쪽 아래 손잡이를 끌면 크기를 바꾼다. "영역 그리기"를 켜면 빈 곳을 끌어 새로 그린다.
 */
export default function SplitCanvas(p: CanvasProps) {
  const svg = useRef<SVGSVGElement>(null)
  const [drag, setDrag] = useState<Drag | null>(null)
  const w = p.image.width ?? 1000
  const h = p.image.height ?? 1400
  const handle = Math.max(12, Math.round(w / 60))

  const point = (e: React.PointerEvent) => {
    const el = svg.current!
    const pt = el.createSVGPoint()
    pt.x = e.clientX
    pt.y = e.clientY
    const r = pt.matrixTransform(el.getScreenCTM()!.inverse())
    return { x: Math.round(r.x), y: Math.round(r.y) }
  }

  const clamp = (b: Box): Box => {
    const x = Math.max(0, Math.min(b.x, w - MIN_SIZE))
    const y = Math.max(0, Math.min(b.y, h - MIN_SIZE))
    return { x, y, width: Math.max(MIN_SIZE, Math.min(b.width, w - x)), height: Math.max(MIN_SIZE, Math.min(b.height, h - y)) }
  }

  const start = (e: React.PointerEvent, d: Drag) => {
    e.stopPropagation()
    svg.current!.setPointerCapture(e.pointerId)
    setDrag(d)
  }

  const move = (e: React.PointerEvent) => {
    if (!drag) return
    const at = point(e)
    if (drag.mode === 'create') {
      setDrag({
        ...drag,
        box: {
          x: Math.min(drag.from.x, at.x),
          y: Math.min(drag.from.y, at.y),
          width: Math.abs(at.x - drag.from.x),
          height: Math.abs(at.y - drag.from.y),
        },
      })
      return
    }
    const dx = at.x - drag.from.x
    const dy = at.y - drag.from.y
    const o = drag.orig
    const next =
      drag.mode === 'move'
        ? { ...o, x: o.x + dx, y: o.y + dy }
        : { ...o, width: o.width + dx, height: o.height + dy }
    p.onChangeRegion(drag.key, drag.region, clamp(next))
  }

  const end = () => {
    if (drag?.mode === 'create' && drag.box.width >= MIN_SIZE && drag.box.height >= MIN_SIZE) {
      p.onCreate(clamp(drag.box))
    }
    setDrag(null)
  }

  const lineColor = (keys: string[]) => (keys.length === 0 ? '#cf222e' : keys.length > 1 ? '#bf8700' : null)

  return (
    <svg
      ref={svg}
      className={p.drawing ? 'split-canvas drawing' : 'split-canvas'}
      viewBox={`0 0 ${w} ${h}`}
      onPointerDown={(e) => {
        if (p.drawing) {
          const at = point(e)
          start(e, { mode: 'create', from: at, box: { ...at, width: 0, height: 0 } })
        } else {
          p.onSelect(null)
        }
      }}
      onPointerMove={move}
      onPointerUp={end}
    >
      <defs>
        <pattern id="hatch" width="12" height="12" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
          <line x1="0" y1="0" x2="0" y2="12" stroke="#cf222e" strokeWidth="3" />
        </pattern>
      </defs>
      <image href={p.image.url} x={0} y={0} width={w} height={h} />

      {/* 어느 문제에도 안 들어간 줄(빨강), 두 문제에 들어간 줄(노랑) */}
      {p.image.lines.map((l) => {
        const c = lineColor(l.itemKeys)
        return c ? (
          <rect key={`l${l.index}`} {...l.box} fill={c} fillOpacity={0.15} stroke={c} strokeWidth={2} pointerEvents="none" />
        ) : null
      })}
      {p.image.unread.map((b, i) => (
        <rect key={`u${i}`} {...b} fill="url(#hatch)" fillOpacity={0.4} stroke="#cf222e" pointerEvents="none">
          <title>글자를 읽지 못한 곳</title>
        </rect>
      ))}
      {p.image.figures.map((b, i) => (
        <rect key={`f${i}`} {...b} fill="none" stroke="#57606a" strokeDasharray="8 6" strokeWidth={2} pointerEvents="none" />
      ))}

      {/* 고른 항목이 있으면 나머지는 흐리게, 고른 항목은 맨 위에 굵게 */}
      {[...p.items.map((item, idx) => ({ item, idx }))]
        .sort((a, b) => Number(a.item.key === p.selectedKey) - Number(b.item.key === p.selectedKey))
        .map(({ item, idx }) => {
          const color = COLORS[idx % COLORS.length]
          const selected = item.key === p.selectedKey
          const dimmed = p.selectedKey != null && !selected
          const name = item.kind === 'STEM' ? `공통 지문 ${item.number ?? ''}` : item.number ? `${item.number}번` : '번호 없음'
          const font = Math.max(24, handle * 2)
          return item.regions.map((r, ri) =>
            r.imageId !== p.image.id ? null : (
              <g key={`${item.key}-${ri}`} opacity={dimmed ? 0.35 : 1}>
                <rect
                  x={r.x}
                  y={r.y}
                  width={r.width}
                  height={r.height}
                  fill={color}
                  fillOpacity={selected ? 0.16 : 0.05}
                  stroke={color}
                  strokeWidth={selected ? 7 : 3}
                  strokeDasharray={item.kind === 'STEM' ? '14 8' : undefined}
                  style={{ cursor: p.drawing ? 'crosshair' : 'move' }}
                  onPointerDown={(e) => {
                    if (p.drawing) return
                    p.onSelect(item.key)
                    start(e, { mode: 'move', key: item.key, region: ri, from: point(e), orig: r })
                  }}
                />
                {p.highlight?.key === item.key && p.highlight.region === ri && (
                  <rect className="region-flash" x={r.x} y={r.y} width={r.width} height={r.height} fill="none" stroke="#000" strokeWidth={8} pointerEvents="none" />
                )}
                {/* 이름표: 색 바탕 흰 글씨(고른 항목) / 색 글씨(나머지) */}
                {selected && <rect x={r.x} y={r.y - font * 1.4 < 0 ? r.y : r.y - font * 1.4} width={font * (name.length + (item.regions.length > 1 ? 5 : 0)) * 0.75 + 20} height={font * 1.4} fill={color} pointerEvents="none" />}
                <text
                  x={r.x + 8}
                  y={(selected && r.y - font * 1.4 >= 0 ? r.y - font * 0.4 : r.y + font * 1.05)}
                  fontSize={font}
                  fill={selected ? '#fff' : color}
                  fontWeight="bold"
                  pointerEvents="none"
                >
                  {name}
                  {item.regions.length > 1 ? ` · 영역 ${ri + 1}` : ''}
                </text>
                {selected && (
                  <rect
                    x={r.x + r.width - handle}
                    y={r.y + r.height - handle}
                    width={handle}
                    height={handle}
                    fill={color}
                    style={{ cursor: 'nwse-resize' }}
                    onPointerDown={(e) => start(e, { mode: 'resize', key: item.key, region: ri, from: point(e), orig: r })}
                  >
                    <title>끌어서 크기 바꾸기</title>
                  </rect>
                )}
              </g>
            ),
          )
        })}

      {drag?.mode === 'create' && (
        <rect {...drag.box} fill="#0969da" fillOpacity={0.1} stroke="#0969da" strokeWidth={3} strokeDasharray="6 4" />
      )}
    </svg>
  )
}
