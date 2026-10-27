// 서버 DTO와 같은 모양(백엔드 ProblemDtos, WorksheetDtos)

export type Grade = '중1' | '중2' | '중3' | '고1' | '고2' | '고3' | '기타'
export const GRADES: Grade[] = ['중1', '중2', '중3', '고1', '고2', '고3', '기타']

export type ProblemType = 'CHOICE' | 'SHORT' | 'ESSAY'

export interface ChoiceView {
  number: number
  contentMarkdown: string
  imageType: boolean
}

export interface FigureView {
  marker: string
  url: string
  displayWidth: number
}

export interface ProblemView {
  id: number
  version: number
  type: ProblemType
  textbook: string | null
  grade: string | null
  page: number | null
  originalNumber: string | null
  bodyMarkdown: string
  choices: ChoiceView[]
  answer: string | null
  answerStatus: 'ENTERED' | 'LATER'
  tags: string[]
  group: { id: number; stemMarkdown: string; figures: FigureView[] } | null
  groupOrder: number | null
  figures: FigureView[]
  originProblemId: number | null
}

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export type SpaceSize = 'SMALL' | 'NORMAL' | 'LARGE'

export interface TemplateView {
  id: number
  name: string
  columnCount: number
  builtIn: boolean
}

export interface ProblemSnapshot {
  problemId: number | null
  version: number
  type: ProblemType
  bodyMarkdown: string
  choices: { number: number; contentMarkdown: string; imageType: boolean }[]
  answer: string | null
  answerStatus: 'ENTERED' | 'LATER'
  source: string
  figures: { marker: string; filePath: string; displayWidth: number }[]
  group: { groupId: number; version: number; stemMarkdown: string; figures: { marker: string; filePath: string; displayWidth: number }[] } | null
}

export interface WorksheetItemView {
  itemId: number
  number: number
  problemId: number | null
  space: SpaceSize
  outdated: boolean
  problemDeleted: boolean
  snapshot: ProblemSnapshot
}

export interface WorksheetView {
  id: number
  number: string
  title: string
  date: string
  template: TemplateView
  version: number
  duplicatedFromId: number | null
  createdAt: string
  updatedAt: string
  items: WorksheetItemView[]
}

export interface WorksheetSummary {
  id: number
  number: string
  title: string
  date: string
  templateName: string
  itemCount: number
  outdatedCount: number
  updatedAt: string
}

export interface Difference {
  before: string
  expected: string
  actual: string
}

export interface VerifySummary {
  matched: boolean
  total: number
  mismatches: { key: string; expectedMath: number; actualMath: number; differences: Difference[] }[]
}

export interface GenerationResult {
  token: string
  number: string
  student: VerifySummary
  answers: VerifySummary
  missingFigures: string[]
  leftovers: string[]
  ready: boolean
}

export interface TrashItem {
  id: number
  textbook: string | null
  originalNumber: string | null
  preview: string
  deletedAt: string
  purgeAt: string
}
