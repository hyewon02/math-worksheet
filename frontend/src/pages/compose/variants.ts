import { api } from '../../api/client'
import type { ProblemView, VariantJob } from '../../api/types'

/**
 * 변형 만들기(서버 작업): 원본마다 개수를 보내고, 끝날 때까지 진행 상황을 물어 본다.
 * 서버는 저장된 변형을 먼저 쓰고 모자라면 AI로 만든다(독립 풀이 검산을 통과한 것만).
 */
export async function runVariantJob(
  items: { problemId: number; count: number }[],
  exclude: number[],
  onProgress: (job: VariantJob) => void,
  intervalMs = 1500,
): Promise<VariantJob> {
  const { jobId } = await api.post<{ jobId: string }>('/api/compose/variants', { items, exclude })
  for (;;) {
    const job = await api.get<VariantJob>(`/api/compose/variants/${jobId}`)
    onProgress(job)
    if (job.state === 'DONE') return job
    await new Promise((r) => setTimeout(r, intervalMs))
  }
}

/** 변형으로 바꿀 문제 고르기: 정답이 있고 확인 필요가 아닌 원본에서, 서로 다른 유형부터(설계서 5장 B "변형 포함") */
export function pickForVariants(problems: ProblemView[], count: number): ProblemView[] {
  const usable = problems.filter((p) => p.answer && p.qualityStatus === 'NORMAL' && p.originProblemId == null)
  const out: ProblemView[] = []
  const seen = new Set<number | null>()
  for (const p of usable) {
    if (out.length >= count) break
    if (p.typeId != null && seen.has(p.typeId)) continue
    seen.add(p.typeId)
    out.push(p)
  }
  for (const p of usable) {
    if (out.length >= count) break
    if (!out.includes(p)) out.push(p)
  }
  return out
}

/** 작업 결과의 실패 이유를 사람이 읽을 줄로(같은 이유는 한 번만) */
export function failureLines(job: VariantJob, label: (problemId: number) => string): string[] {
  const lines: string[] = []
  for (const r of job.results) {
    for (const f of new Set(r.failures)) lines.push(`${label(r.problemId)}: ${f}`)
  }
  if (job.stoppedBy) lines.push(`비용 상한에 닿아 멈춤: ${job.stoppedBy}`)
  return lines
}
