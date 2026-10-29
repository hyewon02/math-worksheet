/** 책 등록 화면의 타입과 도우미(서버 BookQueryService·BookController와 맞춘다) */

export type ImportState = 'UNIT_CHECK' | 'CONVERT' | 'SECTION_CHECK' | 'ANALYZE' | 'TYPE_CHECK' | 'DONE' | 'FAILED'
export type FileKind = 'PROBLEM' | 'ANSWER' | 'BOTH'

export interface BookRow {
  id: number
  title: string
  kind: 'TEXTBOOK' | 'WORKBOOK'
  publisher: string
  grade: number
  semester: number | null
  textLayer: 'OK' | 'BROKEN'
  state: ImportState | null
  detail: string | null
  progress: number
  problems: number
  checkCount: number
  createdAt: string
}

export interface FileView {
  id: number
  kind: FileKind
  originalName: string
  pageCount: number
  answerFrom: number | null
  answerTo: number | null
}

export interface RangeView {
  bookFileId: number
  kind: 'PROBLEM' | 'ANSWER'
  fromPage: number
  toPage: number
  printedFrom: number | null
  printedTo: number | null
}

export interface UnitView {
  id: number
  name: string
  sortOrder: number
  ranges: RangeView[]
  standardUnitIds: number[]
}

export interface SectionView {
  id: number
  name: string
  kind: 'LESSON' | 'EXERCISE' | 'ACTIVITY'
  included: boolean
  problemCount: number
  example: string | null
}

export interface TypeView {
  id: number
  standardUnitId: number
  standardUnit: string
  name: string
  description: string | null
  representative: boolean
  confirmed: boolean
  problems: number
}

export interface CheckItem {
  problemId: number
  page: number | null
  number: string | null
  preview: string
  reasons: string[]
}

export interface BookDetail {
  book: BookRow
  error: string | null
  files: FileView[]
  units: UnitView[]
  pagesToConvert: number
  estimatedDollars: number
  sections: SectionView[]
  types: TypeView[]
  checks: CheckItem[]
}

export interface StandardUnitView {
  id: number
  parentId: number | null
  level: 'MID' | 'SMALL'
  name: string
}

export const STATE_LABEL: Record<ImportState, string> = {
  UNIT_CHECK: '단원 확인 대기',
  CONVERT: '변환 중',
  SECTION_CHECK: '구역 확인 대기',
  ANALYZE: '분석 중',
  TYPE_CHECK: '유형 확인 대기',
  DONE: '완료',
  FAILED: '실패',
}

export const FILE_KIND_LABEL: Record<FileKind, string> = { PROBLEM: '문제', ANSWER: '정답', BOTH: '문제+정답' }

/** 프로그램이 일하는 중(화면은 몇 초마다 다시 읽는다) */
export function isWorking(state: ImportState | null): boolean {
  return state === 'CONVERT' || state === 'ANALYZE'
}

/** 선생님이 할 일이 있는 단계 */
export function needsTeacher(state: ImportState | null): boolean {
  return state === 'UNIT_CHECK' || state === 'SECTION_CHECK' || state === 'TYPE_CHECK' || state === 'FAILED'
}

/** 구역 표: 문제가 나온 구역(위)과 빼는 구역(접어 둠)으로 나눈다 */
export function splitSections(sections: SectionView[]): { withProblems: SectionView[]; excluded: SectionView[] } {
  return {
    withProblems: sections.filter((s) => s.problemCount > 0),
    excluded: sections.filter((s) => s.problemCount === 0),
  }
}

/** 쪽 범위 글: "1~54쪽(인쇄 186~277쪽)" */
export function rangeText(r: RangeView): string {
  const file = `${r.fromPage}~${r.toPage}쪽`
  if (r.printedFrom == null && r.printedTo == null) return file
  return `${file}(인쇄 ${r.printedFrom ?? '?'}~${r.printedTo ?? '?'}쪽)`
}

/** 유형을 표준 소단원별로 묶는다(소단원 이름 순서는 처음 나온 순) */
export function groupTypes(types: TypeView[]): { unit: string; types: TypeView[] }[] {
  const out: { unit: string; types: TypeView[] }[] = []
  for (const t of types) {
    let g = out.find((x) => x.unit === t.standardUnit)
    if (!g) {
      g = { unit: t.standardUnit, types: [] }
      out.push(g)
    }
    g.types.push(t)
  }
  return out
}
