import { describe, expect, it } from 'vitest'
import type { DraftItem } from '../../api/types'
import { addRegion, mergeIntoPrevious, removeItem, removeRegion, setKind } from './draftOps'

const box = (y: number) => ({ x: 0, y, width: 100, height: 50 })
const item = (key: string, imageId: number, y: number, extra: Partial<DraftItem> = {}): DraftItem => ({
  key,
  kind: 'PROBLEM',
  number: key,
  groupKey: null,
  regions: [{ imageId, ...box(y) }],
  ...extra,
})
const order = (imageId: number) => imageId

describe('나누기 메모 편집', () => {
  it('앞 항목과 합치면 다음 사진의 앞부분이 앞 문제의 영역 뒤에 붙는다', () => {
    const items = [item('05', 1, 1300), item('cont', 2, 10, { number: null }), item('06', 2, 300)]
    const r = mergeIntoPrevious(items, 'cont')!
    expect(r.items.map((i) => i.key)).toEqual(['05', '06'])
    expect(r.items[0].regions.map((x) => x.imageId)).toEqual([1, 2])
    expect(r.key).toBe('05')
  })

  it('맨 앞 항목은 합칠 앞 항목이 없다', () => {
    expect(mergeIntoPrevious([item('a', 1, 0)], 'a')).toBeNull()
  })

  it('선택이 없을 때 그린 영역은 사진·위치 순서 자리에 새 문제가 된다', () => {
    const items = [item('a', 1, 100), item('b', 2, 100)]
    const r = addRegion(items, null, 1, box(500), order)
    expect(r.items.map((i) => i.key)).toEqual(['a', r.key, 'b'])
    expect(r.items[1].number).toBeNull()
  })

  it('선택한 문제에 영역을 더할 수 있다(2단 쪽)', () => {
    const r = addRegion([item('a', 1, 100)], 'a', 1, box(800), order)
    expect(r.items[0].regions).toHaveLength(2)
  })

  it('영역을 모두 지운 문제는 사라지고, 지운 공통 지문을 가리키던 묶음은 풀린다', () => {
    const items = [item('stem', 1, 0, { kind: 'STEM' }), item('1', 1, 100, { groupKey: 'stem' })]
    const r = removeRegion(items, 'stem', 0)
    expect(r.map((i) => i.key)).toEqual(['1'])
    expect(r[0].groupKey).toBeNull()
    expect(removeItem(items, 'stem')[0].groupKey).toBeNull()
  })

  it('공통 지문을 문제로 바꾸면 하위 문제의 묶음이 풀린다', () => {
    const items = [item('stem', 1, 0, { kind: 'STEM' }), item('1', 1, 100, { groupKey: 'stem' })]
    const r = setKind(items, 'stem', 'PROBLEM')
    expect(r[1].groupKey).toBeNull()
  })
})
