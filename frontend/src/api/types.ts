// 서버 DTO(백엔드 BatchDtos, SplitDtos, ReviewDtos)와 같은 모양

export type Grade = '중1' | '중2' | '중3' | '고1' | '고2' | '고3' | '기타'
export const GRADES: Grade[] = ['중1', '중2', '중3', '고1', '고2', '고3', '기타']

export interface Estimate {
  newImages: number
  estimatedUsd: number
  monthCalls: number
  monthUsd: number
  limitUsd: number | null
  overLimit: boolean
}

export interface PathGuess {
  grade: string | null
  textbook: string | null
  similarTextbook: string | null
}

export interface Skipped {
  name: string
  reason: string
}

export interface FolderCheck {
  folderName: string
  guess: PathGuess
  images: string[]
  skipped: Skipped[]
  estimate: Estimate
}

export type OcrStatus = 'NOT_STARTED' | 'WAITING' | 'RUNNING' | 'DONE' | 'FAILED'

export interface ImageView {
  id: number
  name: string
  url: string
  width: number | null
  height: number | null
  ocrStatus: OcrStatus
  attempts: number
  error: string | null
  keyProblem: boolean
  splitConfirmed: boolean
}

export interface BatchView {
  id: number
  textbook: string
  grade: string
  folderName: string | null
  createdAt: string
  ocrRequested: boolean
  images: ImageView[]
  skipped: Skipped[]
  estimate: Estimate
}

export interface BatchSummary {
  id: number
  textbook: string
  grade: string
  folderName: string | null
  createdAt: string
  images: number
  ocrDone: number
  ocrFailed: number
  splitConfirmed: number
  /** 글자 읽기를 아직 시작하지 않은 사진 수 */
  ocrNotStarted: number
}

export interface OcrStartResult {
  started: boolean
  needsConfirm: boolean
  queued: number
  message: string
  estimate: Estimate
}

export interface JobView {
  id: number
  imageId: number
  batchId: number
  imageName: string
  textbook: string
  status: OcrStatus
  attempts: number
  error: string | null
  keyProblem: boolean
  updatedAt: string
}

export interface Box {
  x: number
  y: number
  width: number
  height: number
}

// ---------- 나누기 ----------

export type ItemKind = 'PROBLEM' | 'STEM'

export interface Region extends Box {
  imageId: number
}

export interface DraftItem {
  key: string
  kind: ItemKind
  number: string | null
  groupKey: string | null
  regions: Region[]
}

export interface ItemView extends DraftItem {
  preview: string
  lineCount: number
  warnings: string[]
}

export interface LineView {
  index: number
  type: string
  box: Box
  itemKeys: string[]
}

export interface ImageSplit {
  id: number
  name: string
  url: string
  width: number | null
  height: number | null
  ocrStatus: OcrStatus
  confirmed: boolean
  lines: LineView[]
  figures: Box[]
  unread: Box[]
  uncovered: number
  overlaps: number
  warnings: string[]
}

export interface SplitView {
  batchId: number
  version: number
  textbook: string
  grade: string
  images: ImageSplit[]
  items: ItemView[]
}

export interface ConfirmResult {
  problemIds: number[]
  split: SplitView
}

// ---------- 검수 ----------

export type ProblemType = 'CHOICE' | 'SHORT' | 'ESSAY'
export type ReviewStatus = 'SPLIT_PENDING' | 'REVIEW_PENDING' | 'ON_HOLD' | 'CONVERT_ERROR' | 'DONE'
export type MarkReason = 'SPLIT_JAMO' | 'CONJOINING_JAMO'

export interface RegionView {
  imageId: number
  imageUrl: string
  imageWidth: number | null
  imageHeight: number | null
  box: Box
  groupStem: boolean
}

export interface LineHint {
  imageId: number
  box: Box
  text: string
  confidence: number
}

export interface AttachedFigure {
  marker: string
  url: string
  displayWidth: number
  groupStem: boolean
  inBody: boolean
}

export interface TextMark {
  field: string
  start: number
  end: number
  reason: MarkReason
}

export interface GroupView {
  id: number
  version: number
  stemMarkdown: string
  order: number | null
  memberCount: number
}

export interface ReviewView {
  id: number
  version: number
  status: ReviewStatus
  holdMemo: string | null
  type: ProblemType
  textbook: string | null
  grade: string | null
  page: number | null
  originalNumber: string | null
  bodyMarkdown: string
  choices: string[]
  answer: string | null
  answerStatus: 'ENTERED' | 'LATER'
  tags: string[]
  group: GroupView | null
  regions: RegionView[]
  figures: LineHint[]
  attachedFigures: AttachedFigure[]
  lowConfidence: LineHint[]
  marks: TextMark[]
  failedMath: string[]
  notices: string[]
}

export interface ReviewEdit {
  version: number
  type: ProblemType
  bodyMarkdown: string
  choices: string[]
  answer: string | null
  answerLater: boolean
  page: number | null
  tags: string[]
  groupStem?: string | null
  groupVersion?: number | null
  confirmChoiceCount?: boolean
}

export interface CompleteResult {
  id: number
  status: ReviewStatus
  failedMath: string[]
  nextId: number | null
}

export interface FigureResult {
  marker: string
  url: string
  displayWidth: number
  groupStem: boolean
  version: number
}

export interface ReviewSummary {
  id: number
  status: ReviewStatus
  textbook: string | null
  originalNumber: string | null
  preview: string
  holdMemo: string | null
  updatedAt: string
}

export interface WorkStatus {
  ocr: { waiting: number; running: number; done: number; failed: number }
  review: { reviewPending: number; onHold: number; convertError: number; done: number }
  splitPending: BatchSummary[]
}
