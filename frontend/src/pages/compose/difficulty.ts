/** 난이도 정리(설계서 14장 7차): 띠 그래프(하·중·상 비율)와 번호별 표. 난이도가 없으면 중으로 본다(고르기 규칙과 같다) */

export const LEVELS = ['하', '중', '상'] as const
export type Level = (typeof LEVELS)[number]

export function levelOf(difficulty: string | null | undefined): Level {
  return difficulty === '하' || difficulty === '상' ? difficulty : '중'
}

export interface DifficultySummary {
  counts: Record<Level, number>
  /** 띠 그래프 폭(%) 합 100. 문제가 없으면 모두 0 */
  percents: Record<Level, number>
  /** 번호별 난이도(문제지 번호 순) */
  rows: { number: number; level: Level }[]
}

export function summarize(levels: (string | null | undefined)[]): DifficultySummary {
  const counts: Record<Level, number> = { 하: 0, 중: 0, 상: 0 }
  const rows = levels.map((d, i) => {
    const level = levelOf(d)
    counts[level]++
    return { number: i + 1, level }
  })
  const total = levels.length
  const percents: Record<Level, number> = { 하: 0, 중: 0, 상: 0 }
  if (total > 0) {
    // 반올림 합이 100이 되게 마지막(상)에 나머지를 준다
    percents.하 = Math.round((counts.하 / total) * 100)
    percents.중 = Math.round((counts.중 / total) * 100)
    percents.상 = Math.max(0, 100 - percents.하 - percents.중)
  }
  return { counts, percents, rows }
}
