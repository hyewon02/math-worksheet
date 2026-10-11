import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api, ApiError } from '../../api/client'
import type { ConfirmResult, DraftItem, ItemView, SplitView } from '../../api/types'
import SplitCanvas, { COLOR_NAMES, COLORS } from './SplitCanvas'
import { addRegion, changeRegion, mergeIntoPrevious, removeItem, removeRegion, setGroup, setKind, setNumber } from './draftOps'

const SAVE_DELAY_MS = 1200

/**
 * 검수 화면 ① 나누기 단계(설계서 7장). 사진 위 문제 영역을 고치고, 다음 사진과 합치고, 묶음을 정해 확정한다.
 * 고친 내용은 나누기 메모(초안)에 자동 저장되고, 확정하면 문제마다 검수 대기 문제가 생긴다.
 */
export default function SplitPage() {
  const { batchId } = useParams()
  const [view, setView] = useState<SplitView | null>(null)
  const [items, setItems] = useState<DraftItem[]>([])
  const [imageId, setImageId] = useState<number | null>(null)
  const [selected, setSelected] = useState<string | null>(null)
  const [highlight, setHighlight] = useState<{ key: string; region: number } | null>(null)
  const [drawing, setDrawing] = useState(false)
  const [dirty, setDirty] = useState(false)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)
  const [done, setDone] = useState<ConfirmResult | null>(null)
  const version = useRef(0)
  const saveTimer = useRef<number | undefined>(undefined)

  const apply = useCallback((v: SplitView) => {
    setView(v)
    version.current = v.version
    setItems(v.items.map(({ key, kind, number, groupKey, regions }) => ({ key, kind, number, groupKey, regions })))
    setDirty(false)
    setImageId((cur) => cur ?? v.images.find((i) => !i.confirmed && i.ocrStatus === 'DONE')?.id ?? v.images[0]?.id ?? null)
  }, [])

  const load = useCallback(async () => {
    try {
      apply(await api.get<SplitView>(`/api/batches/${batchId}/split`))
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }, [apply, batchId])

  useEffect(() => {
    load()
  }, [load])

  const save = useCallback(
    async (draft: DraftItem[]) => {
      setSaving(true)
      try {
        const v = await api.put<SplitView>(`/api/batches/${batchId}/split`, { version: version.current, draft: { items: draft } })
        setView(v)
        version.current = v.version
        setDirty(false)
        setError(null)
        return true
      } catch (e) {
        const err = e as ApiError
        if (err.conflict) {
          setError('다른 분이 먼저 고쳤거나 새 사진의 추천이 들어왔습니다. 최신 내용을 다시 불러왔습니다.')
          await load()
        } else {
          setError(err.message)
        }
        return false
      } finally {
        setSaving(false)
      }
    },
    [batchId, load],
  )

  /** 고친 내용은 잠시 뒤 자동 저장(서버가 경고·미리보기를 다시 계산) */
  const edit = (next: DraftItem[]) => {
    setItems(next)
    setDirty(true)
    window.clearTimeout(saveTimer.current)
    saveTimer.current = window.setTimeout(() => save(next), SAVE_DELAY_MS)
  }

  const flush = async () => {
    window.clearTimeout(saveTimer.current)
    return dirty ? save(items) : true
  }

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Delete' && selected && !(e.target instanceof HTMLInputElement)) {
        edit(removeItem(items, selected))
        setSelected(null)
      }
      if (e.key === 'Escape') setDrawing(false)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  })

  const order = useMemo(() => {
    const m = new Map<number, number>()
    view?.images.forEach((im, i) => m.set(im.id, i))
    return (id: number) => m.get(id) ?? 0
  }, [view])

  if (!view) return <div className="page">{error ? <div className="error">{error}</div> : '불러오는 중…'}</div>
  const image = view.images.find((i) => i.id === imageId) ?? null
  const itemViews = new Map(view.items.map((i) => [i.key, i]))
  const onImage = items.filter((it) => it.regions.some((r) => r.imageId === imageId))
  const selectedItem = items.find((i) => i.key === selected) ?? null
  const stems = items.filter((i) => i.kind === 'STEM')
  const colorOf = (key: string) => COLORS[items.findIndex((i) => i.key === key) % COLORS.length]
  const colorNameOf = (key: string) => COLOR_NAMES[items.findIndex((i) => i.key === key) % COLOR_NAMES.length]
  const nameOf = (it: DraftItem) => (it.kind === 'STEM' ? `공통 지문 ${it.number ?? ''}` : it.number ? `${it.number}번` : '번호 없음')

  return (
    <div className="split-page">
      <header className="split-header">
        <strong>
          나누기 · {view.textbook} {view.grade}
        </strong>
        <span className="help">{saving ? '저장 중…' : dirty ? '고친 내용 저장 대기' : '저장됨'}</span>
        <button className={drawing ? 'primary' : ''} onClick={() => setDrawing(!drawing)} title="빈 곳을 끌어 영역을 그립니다(Esc로 끝)">
          {drawing ? '영역 그리기 끝내기' : '영역 그리기'}
        </button>
        <button className="primary" onClick={async () => (await flush()) && setConfirming(true)}>
          확정…
        </button>
      </header>
      {error && <div className="error">{error}</div>}
      {done && (
        <div className="ok">
          문제 {done.problemIds.length}개가 검수 대기로 넘어갔습니다. <Link to="/review">검수 시작</Link>
        </div>
      )}

      <div className="split-body">
        <aside className="split-images">
          {view.images.map((im, i) => (
            <button key={im.id} className={im.id === imageId ? 'image-tab active' : 'image-tab'} onClick={() => setImageId(im.id)}>
              {i + 1}. {im.name}
              <br />
              <small>
                {im.confirmed ? '확정됨' : im.ocrStatus === 'DONE' ? `안 들어간 줄 ${im.uncovered}` : ocrLabel(im.ocrStatus)}
                {im.overlaps > 0 && ` · 겹침 ${im.overlaps}`}
              </small>
            </button>
          ))}
        </aside>

        <main className="split-main">
          {!image ? null : image.confirmed ? (
            <p className="help">이 사진은 나누기를 확정했습니다. 문제는 검수 목록에 있습니다.</p>
          ) : image.ocrStatus !== 'DONE' ? (
            <p className="help">아직 글자 읽기가 끝나지 않았습니다({ocrLabel(image.ocrStatus)}).</p>
          ) : (
            <SplitCanvas
              image={image}
              items={items}
              selectedKey={selected}
              highlight={highlight}
              drawing={drawing}
              onSelect={setSelected}
              onChangeRegion={(key, region, box) => edit(changeRegion(items, key, region, box))}
              onCreate={(box) => {
                const r = addRegion(items, selected, image.id, box, order)
                edit(r.items)
                setSelected(r.key)
                setDrawing(false)
              }}
            />
          )}
        </main>

        <aside className="split-side">
          {image && image.warnings.map((w) => <div key={w} className="warning">{w}</div>)}
          <p className="help legend">
            <span className="swatch red" /> 어느 문제에도 안 들어간 줄 <span className="swatch yellow" /> 두 문제에 들어간 줄 · 빗금: 못 읽은 곳 ·
            점선: 그림
          </p>

          {selectedItem && (
            <div className="card item-editor" style={{ borderColor: colorOf(selectedItem.key) }}>
              <div className="item-editor-title" style={{ background: colorOf(selectedItem.key) }}>
                <span>
                  선택한 항목: <strong>{nameOf(selectedItem)}</strong>
                </span>
                <button className="close" onClick={() => setSelected(null)} title="선택 해제">
                  ✕
                </button>
              </div>
              <p className="help">
                사진에서 <strong style={{ color: colorOf(selectedItem.key) }}>굵은 {colorNameOf(selectedItem.key)} 상자</strong>
                {selectedItem.regions.length > 1 ? `(영역 ${selectedItem.regions.length}개)` : ''}를 고칩니다. 상자를 끌면 옮겨지고, 오른쪽
                아래 네모를 끌면 크기가 바뀝니다.
              </p>
              {selectedItem.regions.some((r) => r.imageId !== imageId) && (
                <p className="help">다른 사진에도 이 항목의 영역이 있습니다(앞·뒤 사진과 합친 문제).</p>
              )}
              <label>
                원번호
                <input value={selectedItem.number ?? ''} onChange={(e) => edit(setNumber(items, selectedItem.key, e.target.value))} />
              </label>
              <label>
                <input
                  type="checkbox"
                  checked={selectedItem.kind === 'STEM'}
                  onChange={(e) => edit(setKind(items, selectedItem.key, e.target.checked ? 'STEM' : 'PROBLEM'))}
                />
                공통 지문([3~4]처럼 여러 문제가 같이 씀)
              </label>
              {selectedItem.kind === 'PROBLEM' && (
                <label>
                  묶음
                  <select
                    value={selectedItem.groupKey ?? ''}
                    onChange={(e) => edit(setGroup(items, selectedItem.key, e.target.value || null))}
                  >
                    <option value="">묶음 아님</option>
                    {stems.map((s) => (
                      <option key={s.key} value={s.key}>
                        공통 지문 {s.number ?? ''}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              <div className="row">
                <button
                  onClick={() => {
                    const r = mergeIntoPrevious(items, selectedItem.key)
                    if (r) {
                      edit(r.items)
                      setSelected(r.key)
                    }
                  }}
                  title="쪽 끝에서 잘려 이 사진으로 이어진 부분을 앞 문제에 붙입니다"
                >
                  앞 항목과 합치기
                </button>
                <button onClick={() => setDrawing(true)} title="2단 쪽처럼 영역이 떨어져 있을 때">
                  영역 더 그리기
                </button>
              </div>
              <div className="row">
                {selectedItem.regions.map((r, ri) =>
                  r.imageId === imageId ? (
                    <button
                      key={ri}
                      onMouseEnter={() => setHighlight({ key: selectedItem.key, region: ri })}
                      onMouseLeave={() => setHighlight(null)}
                      onClick={() => {
                        setHighlight(null)
                        edit(removeRegion(items, selectedItem.key, ri))
                      }}
                    >
                      영역 {ri + 1} 지우기
                    </button>
                  ) : null,
                )}
                <button
                  className="danger"
                  onClick={() => {
                    edit(removeItem(items, selectedItem.key))
                    setSelected(null)
                  }}
                >
                  이 항목 지우기
                </button>
              </div>
            </div>
          )}

          <ol className="item-list">
            {onImage.map((it) => (
              <ItemRow
                key={it.key}
                item={it}
                view={itemViews.get(it.key)}
                color={colorOf(it.key)}
                selected={it.key === selected}
                stem={stems.find((s) => s.key === it.groupKey)}
                onClick={() => setSelected(it.key)}
              />
            ))}
          </ol>
        </aside>
      </div>

      {confirming && (
        <ConfirmDialog
          view={view}
          onClose={() => setConfirming(false)}
          onDone={(r) => {
            setConfirming(false)
            setDone(r)
            apply(r.split)
          }}
          version={version.current}
        />
      )}
    </div>
  )
}

function ocrLabel(s: string): string {
  return { NOT_STARTED: '글자 읽기 시작 전', WAITING: '글자 읽기 대기', RUNNING: '글자 읽는 중', DONE: '완료', FAILED: '글자 읽기 실패' }[s] ?? s
}

function ItemRow(p: { item: DraftItem; view?: ItemView; color: string; selected: boolean; stem?: DraftItem; onClick: () => void }) {
  return (
    <li className={p.selected ? 'item selected' : 'item'} style={{ borderLeftColor: p.color }} onClick={p.onClick}>
      <strong>{p.item.kind === 'STEM' ? `공통 지문 ${p.item.number ?? ''}` : p.item.number ? `${p.item.number}번` : '번호 없음'}</strong>
      {p.stem && <span className="help"> · 묶음 {p.stem.number}</span>}
      {p.item.regions.length > 1 && <span className="help"> · 영역 {p.item.regions.length}개</span>}
      {p.view && <div className="preview-line">{p.view.preview || '(글자 없음)'}</div>}
      {p.view?.warnings.map((w) => (
        <div key={w} className="warning small">
          {w}
        </div>
      ))}
    </li>
  )
}

function ConfirmDialog(p: { view: SplitView; version: number; onClose: () => void; onDone: (r: ConfirmResult) => void }) {
  const ready = p.view.images.filter((i) => !i.confirmed && i.ocrStatus === 'DONE')
  const [chosen, setChosen] = useState<Set<number>>(new Set(ready.map((i) => i.id)))
  const [ignore, setIgnore] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const uncovered = ready.filter((i) => chosen.has(i.id)).reduce((n, i) => n + i.uncovered, 0)

  const confirm = async () => {
    setError(null)
    try {
      p.onDone(
        await api.post<ConfirmResult>(`/api/batches/${p.view.batchId}/split/confirm`, {
          version: p.version,
          imageIds: [...chosen],
          ignoreUncovered: ignore,
        }),
      )
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  return (
    <div className="dialog-backdrop" onClick={p.onClose}>
      <div className="dialog" onClick={(e) => e.stopPropagation()}>
        <h2>나누기 확정</h2>
        <p className="help">확정한 사진의 문제는 검수 대기로 넘어가고, 이 화면에서는 더 고칠 수 없습니다.</p>
        {ready.map((i) => (
          <label key={i.id} className="check">
            <input
              type="checkbox"
              checked={chosen.has(i.id)}
              onChange={(e) => {
                const next = new Set(chosen)
                if (e.target.checked) next.add(i.id)
                else next.delete(i.id)
                setChosen(next)
              }}
            />
            {i.name} {i.uncovered > 0 && <span className="help">(안 들어간 줄 {i.uncovered})</span>}
          </label>
        ))}
        {uncovered > 0 && (
          <label className="check">
            <input type="checkbox" checked={ignore} onChange={(e) => setIgnore(e.target.checked)} />
            어느 문제에도 안 들어간 줄 {uncovered}개는 문제가 아닙니다(머리말, 풀이 등)
          </label>
        )}
        {error && <div className="error">{error}</div>}
        <div className="row">
          <button className="primary" onClick={confirm} disabled={chosen.size === 0}>
            사진 {chosen.size}장 확정
          </button>
          <button onClick={p.onClose}>취소</button>
        </div>
      </div>
    </div>
  )
}
