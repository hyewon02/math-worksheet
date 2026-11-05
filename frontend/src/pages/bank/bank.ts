import type { ProblemView } from '../../api/types'
import { addProblem, contains, type ComposeDraft } from '../compose/draft'

/** 문제 고르기 화면에서 고른 문제. 쪽을 넘겨도 남도록 문제째 들고 있다 */
export type Selection = Record<number, ProblemView>

export function toggleSelected(selection: Selection, problem: ProblemView): Selection {
  const next = { ...selection }
  if (next[problem.id]) delete next[problem.id]
  else next[problem.id] = problem
  return next
}

/** 보이는 문제가 모두 골라져 있는가 */
export function allSelected(selection: Selection, list: ProblemView[]): boolean {
  return list.length > 0 && list.every((p) => selection[p.id])
}

/** "전체 선택": 보이는 문제를 모두 고르거나, 이미 다 골랐으면 보이는 문제만 뺀다 */
export function toggleAll(selection: Selection, list: ProblemView[]): Selection {
  const next = { ...selection }
  if (allSelected(selection, list)) list.forEach((p) => delete next[p.id])
  else list.forEach((p) => (next[p.id] = p))
  return next
}

/** 고른 문제를 담는다. 이미 담은 문제는 건너뛴다. 담는 것은 검수가 아니라 품질 상태를 바꾸지 않는다(설계서 14장 11-03) */
export function addSelected(draft: ComposeDraft, selection: Selection): ComposeDraft {
  return Object.values(selection).reduce((d, p) => (contains(d, p.id) ? d : addProblem(d, p)), draft)
}

/** 다음 하위 문항 번호 표시: 본문에 있는 (n) 중 가장 큰 번호 + 1 */
export function nextSubMarker(body: string): string {
  const numbers = [...body.matchAll(/^\s*\((\d+)\)/gm)].map((m) => Number(m[1]))
  return `(${(numbers.length ? Math.max(...numbers) : 0) + 1}) `
}

/** 칩을 다시 누르면 조건을 끈다 */
export function toggleChip(current: string, value: string): string {
  return current === value ? '' : value
}
