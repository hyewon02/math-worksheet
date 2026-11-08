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
  /** 원래 인쇄 크기(cm). 있으면 '원본 크기'로 되돌릴 수 있다 */
  originalWidthCm?: number | null
  marker: string
  url: string
  displayWidth: number
  /** 인쇄 너비(cm). 없으면 단 너비 대비 % */
  widthCm?: number | null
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
  qualityStatus: QualityStatus
  qualityReasons: string[]
  group: { id: number; stemMarkdown: string; figures: FigureView[] } | null
  groupOrder: number | null
  figures: FigureView[]
  originProblemId: number | null
  /** AI가 쓴 해설 요약(원본과 구분해 표시) */
  explanationSummary: string | null
  rubric: string | null
  difficulty: string | null
  essay: boolean
  simple: boolean
  sourceKind: 'ORIGINAL' | 'TEACHER_VARIANT' | 'AI_VARIANT'
  /** 원본 쪽(책 PDF). 직접 만든 문제는 없음 */
  source: { bookFileId: number; filePage: number; printedPage: number | null; imageUrl: string } | null
  bookId: number | null
  unitId: number | null
  /** 풀이 유형 */
  typeId: number | null
  /** 표시 보정을 적용한 본문(저장 본문은 그대로). 보정이 없으면 null */
  displayMarkdown?: string | null
  /** 정답지 풀이 원문(읽기 전용, 등록 때 짝지은 것) */
  explanationSource?: string | null
  /** 정답이 그림인 문제(글 정답이 없으면 답지에 '정답지 해설 참고') */
  figureAnswer?: boolean
  /** 정답지 그 쪽(11-07 이후 등록한 책만) */
  answerSource?: { bookFileId: number; filePage: number; printedPage: number | null; imageUrl: string } | null
}

/** 문제 고르기 화면의 칩 숫자 */
export interface Facets {
  total: number
  check: number
  excluded: number
  types: Record<ProblemType, number>
  difficulty: Record<string, number>
}

/** 문제 고치기 저장 결과. failedMath: Word 수식으로 바뀌지 않는 수식 */
export interface EditResult {
  problem: ProblemView
  failedMath: string[]
  warning: string | null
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
  /** 이 문항 앞의 회차 제목(유형 연습지, 예: 유사문제 1회). 제목이 나오면 번호가 1부터 */
  sectionTitle?: string | null
  /** 문제 위 유형 이름 */
  typeLabel?: string | null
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

/** 정상 / 확인 필요(사유 목록) / 제외(시험지에 쓰지 않음) */
export type QualityStatus = 'NORMAL' | 'CHECK' | 'EXCLUDED'

/** 시험지 만들기 방식. 유형 변형 연습지는 5단계 */
export type ComposeMode = 'AUTO' | 'UNIT_ALL'

/** 문제 고르기 조건(POST /api/compose/select). 바꾸기도 같은 조건으로 찾는다 */
export interface SelectRequest {
  mode: ComposeMode
  baseBookId: number | null
  unitIds: number[]
  bookIds: number[]
  count: number | null
  types: ProblemType[] | null
  difficulty: Record<string, number> | null
  bookCounts: Record<string, number> | null
  seed: number | null
}

export interface SelectResult {
  problemIds: number[]
  candidates: number
  warnings: string[]
  /** 범위 안에서 단순 문제라 뺀 문제 */
  simpleIds: number[]
}

export interface Swapped {
  id: number | null
  note: string | null
}

/** 유형 변형 연습지의 대표 문제 한 줄 */
export interface Representative {
  typeId: number
  typeName: string
  standardUnit: string | null
  representativeType: boolean
  problemId: number
  alternatives: number[]
  problems: number
  hasFigure: boolean
  check: boolean
}

/** 변형 만들기 작업 진행 상황 */
/** 뽑힌 문제 AI 확인(해설 요약·독립 풀이·본문 대조). NO_KEY: 키가 없어 하지 않음 */
export interface AiCheckJob {
  id: string
  state: 'RUNNING' | 'DONE' | 'NO_KEY' | 'LIMIT'
  total: number
  done: number
  dollars: number
  stoppedBy: string | null
  problemIds: number[]
  flagged: number[]
}

export interface VariantJob {
  id: string
  state: 'RUNNING' | 'DONE'
  total: number
  done: number
  results: { problemId: number; variantIds: number[]; reused: number; failures: string[] }[]
  dollars: number
  stoppedBy: string | null
}
