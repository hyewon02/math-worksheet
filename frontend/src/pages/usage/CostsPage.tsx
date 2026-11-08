import { useEffect, useState } from 'react'
import { api, ApiError } from '../../api/client'
import { dollarText, modelName, shortTime, wonText, type CostPeriod, type CostSummary } from './costs'

/** 몇 초마다 다시 불러 실시간에 가깝게 보여 준다 */
const REFRESH_MS = 5000

/**
 * 사용 요금(11-08 사용자 요청): 돈이 드는 두 곳(AI, Mathpix)의 오늘·이번 달·전체 금액과 최근 호출.
 * 앱이 단가표로 계산한 어림값이고 정확한 금액은 각 회사 청구서가 기준이다.
 */
export default function CostsPage() {
  const [data, setData] = useState<CostSummary | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [updated, setUpdated] = useState<string>('')

  useEffect(() => {
    let alive = true
    const load = () =>
      api
        .get<CostSummary>('/api/usage/costs')
        .then((d) => {
          if (!alive) return
          setData(d)
          setError(null)
          setUpdated(new Date().toLocaleTimeString('ko-KR'))
        })
        .catch((e) => alive && setError((e as ApiError).message))
    load()
    const timer = window.setInterval(load, REFRESH_MS)
    return () => {
      alive = false
      window.clearInterval(timer)
    }
  }, [])

  return (
    <div className="page costs-page">
      <div className="row">
        <h1 className="grow">사용 요금</h1>
        <span className="help">{updated ? `${updated}에 새로 불러옴 · 5초마다 자동` : '불러오는 중…'}</span>
      </div>
      <p className="help">
        돈이 드는 곳은 두 곳뿐입니다: AI(분류·해설·변형·확인)와 Mathpix(책 PDF 글자 읽기). 금액은 프로그램이 계산한 어림값(1달러 = 1,500원)이고,
        정확한 금액은 각 회사 청구서를 기준으로 합니다. 같은 요청을 다시 쓴 경우는 0원이라 적지 않습니다.
      </p>
      {error && <div className="error">{error}</div>}
      {data && (
        <>
          <div className="cost-cards">
            <PeriodCard title="오늘" p={data.today} />
            <PeriodCard title="이번 달" p={data.month} />
            <PeriodCard title="전체" p={data.total} />
          </div>

          <section className="card">
            <h2>이번 달 쓰임새</h2>
            {data.month.lines.length === 0 ? (
              <p className="help">이번 달에는 아직 돈이 든 호출이 없습니다.</p>
            ) : (
              <table className="cost-table">
                <thead>
                  <tr>
                    <th>어디에</th>
                    <th>횟수</th>
                    <th>금액</th>
                  </tr>
                </thead>
                <tbody>
                  {data.month.lines.map((l) => (
                    <tr key={l.service + l.purpose}>
                      <td>
                        {l.service === 'AI' ? 'AI · ' : 'Mathpix · '}
                        {l.purpose}
                        {l.pages > 0 && ` (${l.pages}쪽)`}
                      </td>
                      <td className="num">{l.calls.toLocaleString('ko-KR')}</td>
                      <td className="num">
                        {wonText(l.dollars)} <span className="help">{dollarText(l.dollars)}</span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section className="card">
            <h2>최근 호출 50개</h2>
            {data.recent.length === 0 ? (
              <p className="help">아직 기록이 없습니다.</p>
            ) : (
              <table className="cost-table">
                <thead>
                  <tr>
                    <th>시각</th>
                    <th className="left">어디에</th>
                    <th>양</th>
                    <th>금액</th>
                  </tr>
                </thead>
                <tbody>
                  {data.recent.map((r, i) => (
                    <tr key={i}>
                      <td>{shortTime(r.at)}</td>
                      <td>
                        {r.purpose} <span className="help">{r.service === 'AI' ? modelName(r.model) : 'Mathpix'}</span>
                      </td>
                      <td className="num help">
                        {r.service === 'AI'
                          ? `주고받은 글 ${(r.inputTokens + r.outputTokens).toLocaleString('ko-KR')}`
                          : `${r.pages}쪽`}
                      </td>
                      <td className="num">{wonText(r.dollars)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}
    </div>
  )
}

function PeriodCard({ title, p }: { title: string; p: CostPeriod }) {
  return (
    <section className="card cost-card">
      <div className="help">{title}</div>
      <div className="cost-big">{wonText(p.dollars)}</div>
      <div className="help">
        AI {wonText(p.aiDollars)} · Mathpix {wonText(p.mathpixDollars)} · {p.calls.toLocaleString('ko-KR')}회
      </div>
    </section>
  )
}
