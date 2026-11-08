import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api, ApiError } from '../../api/client'
import { renderMarkdown } from '../../preview/render'
import { FILE_KIND_LABEL, STATE_LABEL, groupTypes, isWorking, rangeText, splitSections } from './books'
import type { BookDetail, FileView, RangeView, StandardUnitView, TypeView, UnitView } from './books'

/**
 * 책 등록·책 상세(설계서 7장). 등록 단계마다 선생님이 할 일만 보여 준다.
 * 단원 확인 대기 → 변환 중 → 구역 확인 대기 → 분석 중 → 유형 확인 대기 → 완료
 */
export default function BookPage() {
  const { id } = useParams()
  const [detail, setDetail] = useState<BookDetail | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    api
      .get<BookDetail>(`/api/books/${id}`)
      .then((d) => {
        setDetail(d)
        setError(null)
      })
      .catch((e) => setError((e as ApiError).message))
  }, [id])

  useEffect(() => {
    load()
  }, [load])

  // 변환·분석 중에는 몇 초마다 다시 읽는다(앱을 껐다 켜도 서버가 이어서 처리한다)
  useEffect(() => {
    if (!detail || !isWorking(detail.book.state)) return
    const t = setInterval(load, 2500)
    return () => clearInterval(t)
  }, [detail, load])

  const act = async (fn: () => Promise<BookDetail>) => {
    try {
      setDetail(await fn())
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  if (!detail) return <div className="page">{error ? <div className="error">{error}</div> : <p className="help">불러오는 중…</p>}</div>
  const b = detail.book
  return (
    <div className="page">
      <p className="help">
        <Link to="/books">책</Link> ›
      </p>
      <div className="row">
        <h1 className="grow">{b.title}</h1>
        <span className="badge">{b.state ? STATE_LABEL[b.state] : '-'}</span>
      </div>
      <p className="help">
        {b.publisher} · 중{b.grade} · {b.kind === 'TEXTBOOK' ? '교과서' : '문제집'} · 문제 {b.problems}개
        {b.checkCount > 0 && ` · 확인 필요 ${b.checkCount}개`}
      </p>
      {b.textLayer === 'BROKEN' && (
        <div className="warning">이 책은 PDF 속 글자를 한글로 읽을 수 없어서 단원 이름을 파일 이름에서 가져왔습니다. 단원 이름을 확인해 주세요.</div>
      )}
      {error && <div className="error">{error}</div>}

      {b.state === 'UNIT_CHECK' && <UnitStep detail={detail} act={act} />}
      {isWorking(b.state) && (
        <section className="card">
          <h2>{b.state === 'CONVERT' ? '변환하는 중' : '문제를 나누고 정리하는 중'}</h2>
          <div className="progress">
            <div className="progress-bar" style={{ width: `${b.progress}%` }} />
          </div>
          <p className="help">{b.detail} · 이 화면을 닫아도 계속 진행됩니다.</p>
        </section>
      )}
      {b.state === 'SECTION_CHECK' && <SectionStep detail={detail} act={act} />}
      {b.state === 'TYPE_CHECK' && <TypeStep detail={detail} act={act} />}
      {b.state === 'FAILED' && (
        <section className="card">
          <div className="error">
            등록이 멈췄습니다: {detail.error ?? b.detail}
          </div>
          <button className="primary" onClick={() => act(() => api.post<BookDetail>(`/api/books/${b.id}/retry`))}>
            다시 시도
          </button>
        </section>
      )}
      {b.state === 'DONE' && (
        <div className="ok">
          등록을 마쳤습니다. {b.detail} <Link className="button primary" to={`/bank?book=${b.id}`}>이 책의 문제 고르기</Link>
        </div>
      )}
      {b.state === 'DONE' && (
        <section className="card reanalyze">
          <h2>다시 분석</h2>
          <p className="help">
            프로그램이 고쳐진 뒤(문제 나누기·정답 찾기·빈칸 등) 이 책에도 새 규칙을 적용합니다. 저장해 둔 글자 읽기 결과를 다시 쓰므로 글자
            읽기 비용은 들지 않습니다. AI 분류는 다시 하므로 문제 100개에 약 40원이 듭니다. 이 책의 문제를 지우고 새로 만들기 때문에, 문제지에
            담았거나 선생님이 고친 문제가 있으면 할 수 없습니다.
          </p>
          <button
            onClick={() => {
              if (window.confirm('이 책의 문제를 지우고 처음부터 다시 나눕니다. 끝나면 대표 유형 확인부터 다시 합니다. 다시 분석할까요?')) {
                act(() => api.post<BookDetail>(`/api/books/${b.id}/reanalyze`))
              }
            }}
          >
            다시 분석
          </button>
        </section>
      )}
      {(b.state === 'TYPE_CHECK' || b.state === 'DONE') && <CheckList detail={detail} />}
    </div>
  )
}

type Act = (fn: () => Promise<BookDetail>) => Promise<void>

/** 문제 첫머리 미리보기: 수식은 그려서 보여 준다(원문 글자를 선생님에게 보이지 않게). 그림 자리는 "(그림)" */
function Preview(p: { text: string | null }) {
  if (!p.text) return null
  const html = renderMarkdown(p.text.replace(/\[그림:[^\]]+\]/g, '(그림)'))
  return <span className="rendered inline" dangerouslySetInnerHTML={{ __html: html }} />
}

// ---------- 단원 표 ----------

function UnitStep(p: { detail: BookDetail; act: Act }) {
  const d = p.detail
  const [standard, setStandard] = useState<StandardUnitView[]>([])
  const [confirming, setConfirming] = useState(false)

  useEffect(() => {
    api.get<StandardUnitView[]>(`/api/standard-units?grade=${d.book.grade}`).then(setStandard).catch(() => undefined)
  }, [d.book.grade])

  return (
    <section className="card">
      <h2>1. 단원 표 확인</h2>
      <p className="help">
        단원마다 문제 쪽과 정답 쪽을 확인해 주세요. 책 전체가 한 파일이면 단원을 더해 쪽을 나눠 주세요. 쪽은 PDF 파일 안의 쪽 번호입니다.
      </p>
      {d.units.map((u) => (
        <UnitEditor key={u.id} bookId={d.book.id} unit={u} files={d.files} standard={standard} act={p.act} />
      ))}
      <div className="row">
        <button onClick={() => p.act(() => api.post<BookDetail>(`/api/books/${d.book.id}/units`, { name: '새 단원', ranges: [] }))}>
          단원 더하기
        </button>
        <span className="spacer" />
        <span className="help">
          새로 변환할 쪽 {d.pagesToConvert}쪽 · 예상 비용 약 ${d.estimatedDollars.toFixed(2)}
        </span>
        <button className="primary" onClick={() => setConfirming(true)} disabled={d.units.length === 0}>
          확인하고 변환 시작
        </button>
      </div>
      {confirming && (
        <div className="dialog-backdrop">
          <div className="dialog">
            <h2>변환을 시작할까요?</h2>
            <p>
              {d.pagesToConvert}쪽을 변환합니다. 예상 비용은 약 <strong>${d.estimatedDollars.toFixed(2)}</strong>입니다(쪽당 $0.005). 이미
              변환한 쪽은 다시 변환하지 않습니다.
            </p>
            <div className="row">
              <span className="spacer" />
              <button onClick={() => setConfirming(false)}>취소</button>
              <button
                className="primary"
                onClick={() => {
                  setConfirming(false)
                  p.act(() => api.post<BookDetail>(`/api/books/${d.book.id}/confirm-units`))
                }}
              >
                변환 시작
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}

function UnitEditor(p: { bookId: number; unit: UnitView; files: FileView[]; standard: StandardUnitView[]; act: Act }) {
  const [name, setName] = useState(p.unit.name)
  const [ranges, setRanges] = useState<RangeView[]>(p.unit.ranges)
  const [linked, setLinked] = useState<number[]>(p.unit.standardUnitIds)
  const dirty =
    name !== p.unit.name || JSON.stringify(ranges) !== JSON.stringify(p.unit.ranges) || JSON.stringify(linked) !== JSON.stringify(p.unit.standardUnitIds)
  const fileName = (fid: number) => p.files.find((f) => f.id === fid)?.originalName ?? '파일'
  const mids = p.standard.filter((s) => s.level === 'MID')

  const save = () =>
    p.act(() =>
      api.put<BookDetail>(`/api/books/${p.bookId}/units/${p.unit.id}`, {
        name,
        ranges: ranges.map((r) => ({ bookFileId: r.bookFileId, kind: r.kind, fromPage: r.fromPage, toPage: r.toPage })),
        standardUnitIds: linked,
      }),
    )
  const setRange = (i: number, patch: Partial<RangeView>) => setRanges(ranges.map((r, j) => (j === i ? { ...r, ...patch } : r)))

  return (
    <div className="card">
      <div className="row">
        <input className="grow" value={name} onChange={(e) => setName(e.target.value)} />
        <button className="danger" onClick={() => p.act(() => api.delete<BookDetail>(`/api/books/${p.bookId}/units/${p.unit.id}`))}>
          단원 빼기
        </button>
      </div>
      <table className="list">
        <tbody>
          {ranges.map((r, i) => (
            <tr key={i}>
              <td>{r.kind === 'PROBLEM' ? '문제 쪽' : '정답 쪽'}</td>
              <td>{fileName(r.bookFileId)}</td>
              <td>
                <input className="narrow" type="number" value={r.fromPage} onChange={(e) => setRange(i, { fromPage: Number(e.target.value) })} />~
                <input className="narrow" type="number" value={r.toPage} onChange={(e) => setRange(i, { toPage: Number(e.target.value) })} />
                <span className="help"> {rangeText(r).replace(/^[^(]*/, '')}</span>
              </td>
              <td>
                <button className="link" onClick={() => setRanges(ranges.filter((_, j) => j !== i))}>
                  빼기
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="row">
        {p.files.map((f) => (
          <button
            key={f.id}
            className="link"
            onClick={() =>
              setRanges([...ranges, { bookFileId: f.id, kind: f.kind === 'ANSWER' ? 'ANSWER' : 'PROBLEM', fromPage: 1, toPage: f.pageCount, printedFrom: null, printedTo: null }])
            }
          >
            + {FILE_KIND_LABEL[f.kind]} 쪽 범위({f.originalName})
          </button>
        ))}
      </div>
      <div className="row">
        <span className="help">표준 단원:</span>
        {mids.map((m) => (
          <label key={m.id}>
            <input
              type="checkbox"
              checked={linked.includes(m.id)}
              onChange={(e) => setLinked(e.target.checked ? [...linked, m.id] : linked.filter((x) => x !== m.id))}
            />
            {m.name}
          </label>
        ))}
        {linked.length === 0 && <span className="help">(비워 두면 단원 이름으로 찾습니다)</span>}
      </div>
      {dirty && (
        <div className="row">
          <span className="spacer" />
          <button className="primary" onClick={save}>
            이 단원 저장
          </button>
        </div>
      )}
    </div>
  )
}

// ---------- 구역 표 ----------

function SectionStep(p: { detail: BookDetail; act: Act }) {
  const d = p.detail
  const [included, setIncluded] = useState<Record<number, boolean>>(() => Object.fromEntries(d.sections.map((s) => [s.id, s.included])))
  const [showExcluded, setShowExcluded] = useState(false)
  const { withProblems, excluded } = splitSections(d.sections)
  const row = (s: (typeof d.sections)[number]) => (
    <tr key={s.id}>
      <td>
        <input type="checkbox" checked={included[s.id] ?? false} onChange={(e) => setIncluded({ ...included, [s.id]: e.target.checked })} />
      </td>
      <td>{s.name}</td>
      <td>{s.problemCount > 0 ? `${s.problemCount}문제` : ''}</td>
      <td className="help">
        <Preview text={s.example} />
      </td>
    </tr>
  )
  return (
    <section className="card">
      <h2>2. 구역 표 확인</h2>
      <p className="help">시험지에 쓸 구역에 체크해 주세요. 미리 체크한 대로면 그대로 확인만 누르시면 됩니다. 고른 값은 이 출판사의 다음 책에도 씁니다.</p>
      <table className="list">
        <thead>
          <tr>
            <th>뽑기</th>
            <th>구역</th>
            <th>문제 수</th>
            <th>예시</th>
          </tr>
        </thead>
        <tbody>{withProblems.map(row)}</tbody>
      </table>
      {excluded.length > 0 && (
        <p>
          <button className="link" onClick={() => setShowExcluded(!showExcluded)}>
            빼는 구역(활동·O/X 등) {excluded.length}개 {showExcluded ? '접기' : '보기'}
          </button>
        </p>
      )}
      {showExcluded && (
        <table className="list">
          <tbody>{excluded.map(row)}</tbody>
        </table>
      )}
      <div className="row">
        <span className="spacer" />
        <button className="primary" onClick={() => p.act(() => api.post<BookDetail>(`/api/books/${d.book.id}/confirm-sections`, { included }))}>
          확인하고 문제 나누기
        </button>
      </div>
    </section>
  )
}

// ---------- 대표 유형 ----------

function TypeStep(p: { detail: BookDetail; act: Act }) {
  const d = p.detail
  const [edits, setEdits] = useState<Record<number, { name: string; representative: boolean }>>(() =>
    Object.fromEntries(d.types.map((t) => [t.id, { name: t.name, representative: t.representative }])),
  )
  const edit = (t: TypeView, patch: Partial<{ name: string; representative: boolean }>) =>
    setEdits({ ...edits, [t.id]: { ...edits[t.id], ...patch } })
  return (
    <section className="card">
      <h2>3. 대표 유형 확인</h2>
      <p className="help">
        시험지를 만들 때 대표 유형마다 최소 한 문제를 넣습니다. 이름이 어색하면 고치고, 시험에 꼭 나와야 하는 유형만 "대표"로 남겨 주세요.
      </p>
      {groupTypes(d.types).map((g) => (
        <div key={g.unit}>
          <h3>{g.unit}</h3>
          <table className="list">
            <tbody>
              {g.types.map((t) => (
                <tr key={t.id}>
                  <td>
                    <label>
                      <input type="checkbox" checked={edits[t.id]?.representative ?? false} onChange={(e) => edit(t, { representative: e.target.checked })} />
                      대표
                    </label>
                  </td>
                  <td style={{ width: '40%' }}>
                    <input value={edits[t.id]?.name ?? t.name} onChange={(e) => edit(t, { name: e.target.value })} style={{ width: '100%', boxSizing: 'border-box' }} />
                  </td>
                  <td>{t.problems}문제</td>
                  <td className="help">{t.description}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ))}
      <div className="row">
        <span className="spacer" />
        <button className="primary" onClick={() => p.act(() => api.post<BookDetail>(`/api/books/${d.book.id}/confirm-types`, { edits }))}>
          확인하고 등록 마치기
        </button>
      </div>
    </section>
  )
}

// ---------- 확인 필요 ----------

function CheckList(p: { detail: BookDetail }) {
  const list = p.detail.checks
  if (list.length === 0) return null
  return (
    <section className="card">
      <h2>확인 필요 문제 {list.length}개</h2>
      <p className="help">시험지에는 뒷순위로 들어가고, 들어가면 미리보기에서 강조됩니다. 문제은행에서 "이상 없음"이나 "제외"를 눌러 정리할 수 있습니다.</p>
      <table className="list">
        <tbody>
          {list.map((c) => (
            <tr key={c.problemId}>
              <td>
                {c.page != null ? `${c.page}쪽 ` : ''}
                {c.number}
              </td>
              <td className="help">
                <Preview text={c.preview} />
              </td>
              <td className="warning-inline">{c.reasons.join(' · ')}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}
