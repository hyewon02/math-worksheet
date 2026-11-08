import { WON_PER_DOLLAR } from '../compose/aiChecks'

export interface CostLine {
  service: 'AI' | 'MATHPIX'
  purpose: string
  calls: number
  dollars: number
  pages: number
}

export interface CostPeriod {
  dollars: number
  aiDollars: number
  mathpixDollars: number
  calls: number
  lines: CostLine[]
}

export interface CostRecent {
  at: string
  service: 'AI' | 'MATHPIX'
  purpose: string
  model: string | null
  inputTokens: number
  outputTokens: number
  pages: number
  dollars: number
}

export interface CostSummary {
  today: CostPeriod
  month: CostPeriod
  total: CostPeriod
  recent: CostRecent[]
}

/** 원화(1달러 = 1,500원 어림). 1원이 안 되면 소수 한 자리까지 */
export function wonText(dollars: number): string {
  const w = dollars * WON_PER_DOLLAR
  if (w === 0) return '0원'
  if (w < 1) return `${w.toFixed(1)}원`
  return `${Math.round(w).toLocaleString('ko-KR')}원`
}

export function dollarText(dollars: number): string {
  return `$${dollars < 0.01 && dollars > 0 ? dollars.toFixed(4) : dollars.toFixed(2)}`
}

/** 모델 이름을 선생님이 읽기 쉽게 */
export function modelName(model: string | null): string {
  if (!model) return ''
  if (model.includes('haiku')) return 'AI(가벼운 모델)'
  if (model.includes('sonnet')) return 'AI(중간 모델)'
  if (model.includes('opus')) return 'AI(큰 모델)'
  return model
}

/** "2026-11-08T15:30:12" → "11-08 15:30" */
export function shortTime(at: string): string {
  const [date, time] = at.split('T')
  return `${date.slice(5)} ${(time ?? '').slice(0, 5)}`
}
