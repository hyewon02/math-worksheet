import type { Box, DraftItem, ItemKind } from '../../api/types'

/**
 * 나누기 메모(초안) 편집 규칙. 모두 새 배열을 돌려준다(원래 배열은 그대로).
 * 서버는 저장할 때 같은 규칙(영역은 사진 안, 묶음은 공통 지문을 가리킴)을 다시 검사한다.
 */

let counter = 0
export function newKey(): string {
  counter += 1
  return `n${Date.now().toString(36)}${counter}`
}

export function changeRegion(items: DraftItem[], key: string, region: number, box: Box): DraftItem[] {
  return items.map((it) =>
    it.key !== key ? it : { ...it, regions: it.regions.map((r, i) => (i === region ? { ...r, ...box } : r)) },
  )
}

/** 선택한 항목에 영역을 더한다. 선택이 없으면 새 문제를 만든다(사진 순서 자리에) */
export function addRegion(
  items: DraftItem[],
  selectedKey: string | null,
  imageId: number,
  box: Box,
  imageOrder: (imageId: number) => number,
): { items: DraftItem[]; key: string } {
  if (selectedKey && items.some((i) => i.key === selectedKey)) {
    return {
      key: selectedKey,
      items: items.map((it) => (it.key === selectedKey ? { ...it, regions: [...it.regions, { imageId, ...box }] } : it)),
    }
  }
  const item: DraftItem = { key: newKey(), kind: 'PROBLEM', number: null, groupKey: null, regions: [{ imageId, ...box }] }
  return { key: item.key, items: insertInOrder(items, item, imageOrder) }
}

/** 영역 하나를 지운다. 영역이 없어진 항목은 함께 지운다 */
export function removeRegion(items: DraftItem[], key: string, region: number): DraftItem[] {
  return removeEmpty(items.map((it) => (it.key === key ? { ...it, regions: it.regions.filter((_, i) => i !== region) } : it)))
}

/** 항목을 지운다. 공통 지문을 지우면 하위 문제의 묶음 표시도 푼다 */
export function removeItem(items: DraftItem[], key: string): DraftItem[] {
  return items.filter((it) => it.key !== key).map((it) => (it.groupKey === key ? { ...it, groupKey: null } : it))
}

/**
 * 앞 항목과 합치기: 이 항목의 영역을 바로 앞 항목 뒤에 붙인다.
 * 쪽 끝에서 잘려 다음 사진으로 이어진 문제("번호 없음" 항목)를 앞 사진의 문제에 붙일 때 쓴다.
 */
export function mergeIntoPrevious(items: DraftItem[], key: string): { items: DraftItem[]; key: string } | null {
  const at = items.findIndex((it) => it.key === key)
  if (at <= 0) return null
  const prev = items[at - 1]
  const merged = { ...prev, regions: [...prev.regions, ...items[at].regions] }
  const next = items.filter((_, i) => i !== at).map((it) => (it.key === prev.key ? merged : it))
  return { items: next.map((it) => (it.groupKey === key ? { ...it, groupKey: prev.key } : it)), key: prev.key }
}

export function setNumber(items: DraftItem[], key: string, number: string): DraftItem[] {
  const n = number.trim()
  return items.map((it) => (it.key === key ? { ...it, number: n === '' ? null : n } : it))
}

/** 문제 ↔ 공통 지문. 공통 지문으로 바꾸면 묶음 표시를 풀고, 문제로 바꾸면 이 지문을 가리키던 문제들의 묶음을 푼다 */
export function setKind(items: DraftItem[], key: string, kind: ItemKind): DraftItem[] {
  return items.map((it) => {
    if (it.key === key) return { ...it, kind, groupKey: kind === 'STEM' ? null : it.groupKey }
    if (kind === 'PROBLEM' && it.groupKey === key) return { ...it, groupKey: null }
    return it
  })
}

export function setGroup(items: DraftItem[], key: string, groupKey: string | null): DraftItem[] {
  return items.map((it) => (it.key === key ? { ...it, groupKey } : it))
}

function removeEmpty(items: DraftItem[]): DraftItem[] {
  const gone = new Set(items.filter((it) => it.regions.length === 0).map((it) => it.key))
  return items.filter((it) => !gone.has(it.key)).map((it) => (it.groupKey && gone.has(it.groupKey) ? { ...it, groupKey: null } : it))
}

/** 사진 순서, 같은 사진이면 위에서 아래 순서 자리에 넣는다 */
function insertInOrder(items: DraftItem[], item: DraftItem, imageOrder: (imageId: number) => number): DraftItem[] {
  const pos = (it: DraftItem) => {
    const r = it.regions[0]
    return r ? imageOrder(r.imageId) * 1_000_000 + r.y : Number.MAX_SAFE_INTEGER
  }
  const mine = pos(item)
  const at = items.findIndex((it) => pos(it) > mine)
  return at < 0 ? [...items, item] : [...items.slice(0, at), item, ...items.slice(at)]
}
