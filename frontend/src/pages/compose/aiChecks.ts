import { api } from '../../api/client'
import type { AiCheckJob } from '../../api/types'

/** 화면에 보이는 원화(1달러 = 1,500원으로 어림) */
export const WON_PER_DOLLAR = 1500

/**
 * 뽑힌 문제 AI 확인(설계서 5장 B): 미리보기에 들어온 문제를 보내면 서버가 할 일이 남은 원본만 처리한다.
 * 이미 한 문제는 다시 부르지 않는다(비용 없음). 끝날 때까지 진행 상황을 물어 본다.
 */
export async function runAiCheck(
  problemIds: number[],
  onProgress: (job: AiCheckJob) => void,
  intervalMs = 1500,
): Promise<AiCheckJob> {
  let job = await api.post<AiCheckJob>('/api/compose/ai-checks', { problemIds })
  onProgress(job)
  while (job.state === 'RUNNING') {
    await new Promise((r) => setTimeout(r, intervalMs))
    job = await api.get<AiCheckJob>(`/api/compose/ai-checks/${job.id}`)
    onProgress(job)
  }
  return job
}

export function won(dollars: number): string {
  const w = Math.round(dollars * WON_PER_DOLLAR)
  return w < 1 && dollars > 0 ? '1원 미만' : `약 ${w.toLocaleString('ko-KR')}원`
}

/** 진행 막대 옆 한 줄. 할 일이 없었으면 null(아무것도 보이지 않음) */
export function aiCheckLine(job: AiCheckJob): string | null {
  if (job.state === 'NO_KEY') {
    return 'AI 키가 없어 AI 확인을 건너뛰었습니다. 답지 해설은 정답지 풀이 앞부분을 씁니다(설정에서 키를 넣어 주세요).'
  }
  if (job.state === 'LIMIT') {
    return `${job.stoppedBy ?? '월 사용 한도에 닿아 AI 확인을 하지 않았습니다.'} 답지 해설은 정답지 풀이 앞부분을 씁니다.`
  }
  if (job.total === 0) return null
  if (job.state === 'RUNNING') {
    return `AI 확인 중 ${job.done}/${job.total}문제 · ${won(job.dollars)} (해설 요약, 답 다시 풀기, 원본과 글자 대조)`
  }
  const stopped = job.stoppedBy ? ' 비용 상한에 닿아 일부는 하지 못했습니다(답지 해설은 정답지 풀이 앞부분).' : ''
  const flagged = job.flagged.length > 0 ? `확인 필요 ${job.flagged.length}문제가 새로 생겼습니다` : '새로 생긴 확인 필요는 없습니다'
  return `AI 확인 끝: ${job.total}문제, ${flagged} · ${won(job.dollars)}.${stopped}`
}
