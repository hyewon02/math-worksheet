import type { ProblemView, SelectRequest, SpaceSize, WorksheetView } from '../../api/types'

/**
 * 문제지 만들기 초안(담은 문제 목록). 문제은행 화면과 문제지 만들기 화면을 오가도 남도록 이 브라우저에 저장한다
 * (저장된 문제지가 되기 전의 개인 작업 공간. "저장"을 누르면 서버의 문제지가 된다).
 */

export interface DraftItem {
  /** 저장된 문제지의 문항이면 id(스냅샷 유지). 새로 담은 문제는 없음 */
  itemId?: number
  problemId: number | null
  space: SpaceSize
  /** 목록에 보일 이름(예: "○○문제집 중2-1 52쪽 1108번") */
  label: string
  /** 본문 원고(화면이 수식을 그려 두 줄만 보여준다) */
  preview: string
  groupId: number | null
  outdated?: boolean
  problemDeleted?: boolean
  /** 이 문항 앞의 회차 제목(유형 연습지). 제목이 나오면 번호가 1부터 다시 */
  sectionTitle?: string | null
  /** 문제 위 유형 이름(유형 연습지) */
  typeLabel?: string | null
}

export interface ComposeDraft {
  worksheetId: number | null
  version: number | null
  number: string | null
  title: string
  date: string
  templateId: number | null
  items: DraftItem[]
  /** 자동으로 고른 조건(바꾸기에 같은 범위를 쓴다). 문제은행에서 직접 담았으면 없음 */
  selection?: SelectRequest | null
  /** 범위 안에서 단순 문제라 뺀 문제("뺀 문제 보기") */
  simpleIds?: number[]
}

const KEY = 'math-worksheet.compose-draft'

export function emptyDraft(): ComposeDraft {
  return { worksheetId: null, version: null, number: null, title: '', date: '', templateId: null, items: [] }
}

export function loadDraft(): ComposeDraft {
  try {
    const raw = localStorage.getItem(KEY)
    return raw ? { ...emptyDraft(), ...(JSON.parse(raw) as ComposeDraft) } : emptyDraft()
  } catch {
    return emptyDraft()
  }
}

export function saveDraft(d: ComposeDraft): void {
  try {
    localStorage.setItem(KEY, JSON.stringify(d))
  } catch {
    // 저장소를 못 써도 화면은 그대로 동작한다(새로 고치면 담은 목록이 사라질 뿐)
  }
}

export function contains(d: ComposeDraft, problemId: number): boolean {
  return d.items.some((i) => i.problemId === problemId)
}

export function labelOf(p: ProblemView): string {
  return [p.textbook, p.page != null ? `${p.page}쪽` : null, p.originalNumber ? `${p.originalNumber}번` : null]
    .filter(Boolean)
    .join(' ')
}

/** 담기. 같은 묶음의 문제가 이미 있으면 그 바로 뒤에 넣어 묶음이 이어지게 한다([3~4] 번호가 붙으려면 붙어 있어야 함) */
export function addProblem(d: ComposeDraft, p: ProblemView): ComposeDraft {
  if (contains(d, p.id)) return d
  const item: DraftItem = {
    problemId: p.id,
    space: 'NORMAL',
    label: labelOf(p),
    preview: p.bodyMarkdown,
    groupId: p.group?.id ?? null,
  }
  const items = [...d.items]
  const lastOfGroup = item.groupId == null ? -1 : items.map((i) => i.groupId).lastIndexOf(item.groupId)
  if (lastOfGroup >= 0) items.splice(lastOfGroup + 1, 0, item)
  else items.push(item)
  return { ...d, items }
}

function itemOf(p: ProblemView): DraftItem {
  return { problemId: p.id, space: 'NORMAL', label: labelOf(p), preview: p.bodyMarkdown, groupId: p.group?.id ?? null }
}

/**
 * 자동으로 고른 문제로 목록을 바꾼다(고른 순서 그대로). 제목·날짜·형식·저장된 문제지 연결은 둔다.
 * 저장된 문제지의 문항은 새 문제로 바뀌므로 문항 id를 남기지 않는다.
 */
/** 고른 문제 하나와, 유형 연습지면 회차 제목·유형 이름 */
export interface Entry {
  problem: ProblemView
  sectionTitle?: string | null
  typeLabel?: string | null
}

export function replaceWithSelection(d: ComposeDraft, entries: (ProblemView | Entry)[], selection: SelectRequest, simpleIds: number[]): ComposeDraft {
  const items = entries.map((e) => {
    const entry: Entry = 'problem' in e ? e : { problem: e }
    return { ...itemOf(entry.problem), sectionTitle: entry.sectionTitle ?? null, typeLabel: entry.typeLabel ?? null }
  })
  return { ...d, items, selection, simpleIds }
}

/** 다른 문제로 바꾸기: 그 자리에 새 문제(풀이 공간은 그대로) */
export function replaceAt(d: ComposeDraft, index: number, p: ProblemView): ComposeDraft {
  return {
    ...d,
    items: d.items.map((it, i) =>
      i === index ? { ...itemOf(p), space: it.space, sectionTitle: it.sectionTitle, typeLabel: it.typeLabel } : it,
    ),
  }
}

/** 고친 문제의 목록 글자를 새 내용으로 */
export function refreshPreview(d: ComposeDraft, p: ProblemView): ComposeDraft {
  return { ...d, items: d.items.map((it) => (it.problemId === p.id ? { ...it, preview: p.bodyMarkdown, label: labelOf(p) } : it)) }
}

/** 문제 나누기의 뒤 문제를 앞 문제 바로 다음에 넣는다(이미 있으면 그대로) */
export function insertAfter(d: ComposeDraft, afterProblemId: number, p: ProblemView): ComposeDraft {
  if (contains(d, p.id)) return d
  const at = d.items.findIndex((it) => it.problemId === afterProblemId)
  const item: DraftItem = { problemId: p.id, space: 'NORMAL', label: labelOf(p), preview: p.bodyMarkdown, groupId: p.group?.id ?? null }
  const items = [...d.items]
  items.splice(at < 0 ? items.length : at + 1, 0, item)
  return { ...d, items }
}

export function removeAt(d: ComposeDraft, index: number): ComposeDraft {
  return { ...d, items: d.items.filter((_, i) => i !== index) }
}

/** 끌어서 순서 바꾸기 */
export function move(d: ComposeDraft, from: number, to: number): ComposeDraft {
  if (from === to || from < 0 || to < 0 || from >= d.items.length || to >= d.items.length) return d
  const items = [...d.items]
  const [moved] = items.splice(from, 1)
  items.splice(to, 0, moved)
  return { ...d, items }
}

export function setSpace(d: ComposeDraft, index: number, space: SpaceSize): ComposeDraft {
  return { ...d, items: d.items.map((it, i) => (i === index ? { ...it, space } : it)) }
}

/**
 * 문제지 번호: 1부터 차례로. 같은 묶음이 이어지면 [3~4]처럼 묶음 범위도 알려준다(문제지에서 같은 번호가 된다).
 */
export function numbers(d: ComposeDraft): { number: number; groupRange: string | null }[] {
  const out: { number: number; groupRange: string | null }[] = []
  let i = 0
  let base = 0 // 회차 제목이 나오면 번호를 1부터 다시
  while (i < d.items.length) {
    if (d.items[i].sectionTitle) base = i
    const g = d.items[i].groupId
    let end = i + 1
    while (g != null && end < d.items.length && d.items[end].groupId === g && !d.items[end].sectionTitle) end++
    const range = end - i > 1 ? `[${i + 1 - base}~${end - base}]` : null
    for (let k = i; k < end; k++) out.push({ number: k + 1 - base, groupRange: range })
    i = end
  }
  return out
}

/** 같은 묶음 문제가 떨어져 있으면 경고(문제지에서 공통 지문이 두 번 나간다) */
export function splitGroups(d: ComposeDraft): number[] {
  const seen = new Map<number, number>()
  const broken = new Set<number>()
  d.items.forEach((it, i) => {
    if (it.groupId == null) return
    const last = seen.get(it.groupId)
    if (last != null && last !== i - 1) broken.add(it.groupId)
    seen.set(it.groupId, i)
  })
  return [...broken]
}

export function fromWorksheet(w: WorksheetView): ComposeDraft {
  return {
    worksheetId: w.id,
    version: w.version,
    number: w.number,
    title: w.title,
    date: w.date,
    templateId: w.template.id,
    items: w.items.map((it) => ({
      itemId: it.itemId,
      problemId: it.problemId,
      space: it.space,
      label: it.snapshot.source || `문제 ${it.number}`,
      preview: it.snapshot.bodyMarkdown,
      groupId: it.snapshot.group?.groupId ?? null,
      outdated: it.outdated,
      problemDeleted: it.problemDeleted,
      sectionTitle: it.sectionTitle ?? null,
      typeLabel: it.typeLabel ?? null,
    })),
  }
}

/** 서버 저장 요청(WorksheetRequest) */
export function toRequest(d: ComposeDraft) {
  return {
    title: d.title,
    date: d.date || null,
    templateId: d.templateId,
    version: d.version,
    items: d.items.map((it) => {
      // 회차 제목·유형 이름은 있을 때만 보낸다(예전 문제지 요청 모양 그대로)
      const extra = {
        ...(it.sectionTitle ? { sectionTitle: it.sectionTitle } : {}),
        ...(it.typeLabel ? { typeLabel: it.typeLabel } : {}),
      }
      return it.itemId ? { itemId: it.itemId, space: it.space, ...extra } : { problemId: it.problemId, space: it.space, ...extra }
    }),
  }
}
