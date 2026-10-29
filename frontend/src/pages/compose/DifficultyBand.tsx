import { LEVELS, summarize } from './difficulty'

/** 띠 그래프와 번호별 난이도 표(문제지 첫 쪽에 들어갈 모양을 미리 보인다). 문제를 바꾸면 바로 바뀐다 */
export default function DifficultyBand({ levels }: { levels: (string | null | undefined)[] }) {
  if (levels.length === 0) return null
  const s = summarize(levels)
  return (
    <section className="card difficulty-band">
      <div className="band">
        {LEVELS.filter((l) => s.counts[l] > 0).map((l) => (
          <div key={l} className={`band-part level-${l}`} style={{ width: `${s.percents[l]}%` }}>
            {l} {s.counts[l]}
          </div>
        ))}
      </div>
      <table className="level-table">
        <tbody>
          <tr>
            <th>번호</th>
            {s.rows.map((r) => (
              <td key={r.number}>{r.number}</td>
            ))}
          </tr>
          <tr>
            <th>난이도</th>
            {s.rows.map((r) => (
              <td key={r.number} className={`level-${r.level}`}>
                {r.level}
              </td>
            ))}
          </tr>
        </tbody>
      </table>
    </section>
  )
}
