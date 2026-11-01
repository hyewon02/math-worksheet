import { useEffect, useMemo, useState } from 'react'
import { api, ApiError } from '../../api/client'
import type { ProblemType, ProblemView, Representative, SelectRequest, SelectResult, VariantJob } from '../../api/types'
import { renderMarkdown } from '../../preview/render'
import type { BookDetail, BookRow } from '../books/books'
import type { Entry } from './draft'
import { failureLines, pickForVariants, runVariantJob } from './variants'

const TYPES: { value: ProblemType; label: string }[] = [
  { value: 'CHOICE', label: '객관식' },
  { value: 'SHORT', label: '단답형' },
  { value: 'ESSAY', label: '서술형' },
]

/** 화면의 만들기 방식. 유형 변형 연습지는 범위를 자동 선택처럼 정하고 대표 문제의 변형만 싣는다 */
type Mode = 'AUTO' | 'UNIT_ALL' | 'TYPE_PRACTICE'

type Units = { id: number; name: string }[]

interface Props {
  /** 고른 문제(순서대로, 유형 연습지면 회차 제목·유형 이름 포함), 조건, 뺀 단순 문제, 알릴 말 */
  onPicked: (entries: Entry[], request: SelectRequest, simpleIds: number[], warnings: string[]) => void
  hasItems: boolean
}

/**
 * 문제 고르기(설계서 5장 B·7장): 만들기 방식 → 교재·시험 범위 → 문항 수·형식·난이도 → (변형 포함). 고르는 규칙은 서버가 한다.
 * 자동 선택은 기준 교과서의 단원으로 범위를 정하고, 고른 교재에서 같은 범위의 문제를 가져온다.
 * 변형은 서버가 저장된 변형을 먼저 쓰고 모자라면 AI로 만든다(독립 풀이 검산을 통과한 것만).
 */
export default function SelectPanel({ onPicked, hasItems }: Props) {
  const [books, setBooks] = useState<BookRow[]>([])
  const [units, setUnits] = useState<Record<number, Units>>({})
  const [mode, setMode] = useState<Mode>('AUTO')
  const [grade, setGrade] = useState<number | null>(null)
  const [baseBookId, setBaseBookId] = useState<number | null>(null)
  const [bookIds, setBookIds] = useState<number[]>([])
  const [unitIds, setUnitIds] = useState<number[]>([])
  const [count, setCount] = useState(20)
  const [types, setTypes] = useState<ProblemType[]>(['CHOICE', 'SHORT', 'ESSAY'])
  const [useDifficulty, setUseDifficulty] = useState(false)
  const [difficulty, setDifficulty] = useState<Record<string, number>>({ 하: 6, 중: 10, 상: 4 })
  const [withVariants, setWithVariants] = useState(false)
  const [variantCount, setVariantCount] = useState(5)
  const [reps, setReps] = useState<Representative[] | null>(null)
  const [repViews, setRepViews] = useState<Record<number, ProblemView>>({})
  const [chosen, setChosen] = useState<Record<number, number | null>>({}) // 유형 → 고른 문제(null이면 안 씀)
  const [rounds, setRounds] = useState(2)
  const [withOriginals, setWithOriginals] = useState(false)
  const [showLabels, setShowLabels] = useState(true)
  const [busy, setBusy] = useState(false)
  const [progress, setProgress] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [info, setInfo] = useState<string | null>(null)

  useEffect(() => {
    api
      .get<BookRow[]>('/api/books')
      .then((rows) => {
        const done = rows.filter((b) => b.state === 'DONE')
        setBooks(done)
        if (done.length > 0) setGrade(Math.min(...done.map((b) => b.grade)))
      })
      .catch((e) => setError((e as ApiError).message))
  }, [])

  const ofGrade = useMemo(() => books.filter((b) => b.grade === grade), [books, grade])
  const textbooks = ofGrade.filter((b) => b.kind === 'TEXTBOOK')
  const base = ofGrade.find((b) => b.id === baseBookId) ?? null
  const scoped = mode !== 'UNIT_ALL' // 기준 교과서로 범위를 정하는 방식

  // 학년이 바뀌면 기준 교과서·교재를 다시 정한다: 기준 교과서와 문제집은 체크, 다른 출판사 교과서는 빼 둔다
  useEffect(() => {
    const first = textbooks[0]?.id ?? null
    setBaseBookId(first)
    setUnitIds([])
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [grade, books])

  useEffect(() => {
    setBookIds(ofGrade.filter((b) => b.kind === 'WORKBOOK' || b.id === baseBookId).map((b) => b.id))
    if (scoped) setUnitIds([])
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [baseBookId])

  // 범위가 바뀌면 대표 문제 목록은 다시 불러야 한다
  useEffect(() => setReps(null), [mode, baseBookId, unitIds, bookIds, types])

  // 단원 목록은 필요한 책만 불러온다
  const needUnits = scoped ? (baseBookId ? [baseBookId] : []) : bookIds
  useEffect(() => {
    needUnits
      .filter((id) => !units[id])
      .forEach((id) =>
        api
          .get<BookDetail>(`/api/books/${id}`)
          .then((d) => setUnits((u) => ({ ...u, [id]: d.units.map((x) => ({ id: x.id, name: x.name })) })))
          .catch((e) => setError((e as ApiError).message)),
      )
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [needUnits.join(',')])

  const toggle = <T,>(list: T[], v: T) => (list.includes(v) ? list.filter((x) => x !== v) : [...list, v])
  const difficultySum = Object.values(difficulty).reduce((a, b) => a + b, 0)

  const request = (): SelectRequest => ({
    mode: mode === 'UNIT_ALL' ? 'UNIT_ALL' : 'AUTO',
    baseBookId: scoped ? baseBookId : null,
    unitIds,
    bookIds,
    count: mode === 'AUTO' ? count : null,
    types: types.length === 3 ? null : types,
    difficulty: mode === 'AUTO' && useDifficulty ? difficulty : null,
    bookCounts: null,
    seed: Math.floor(Math.random() * 1_000_000_000),
  })

  const batch = (ids: number[]) =>
    ids.length ? api.get<ProblemView[]>(`/api/problems/batch?ids=${ids.join(',')}`) : Promise.resolve([] as ProblemView[])

  const showProgress = (job: VariantJob) =>
    setProgress(`변형 문제 만드는 중 ${job.done}/${job.total}${job.dollars > 0 ? ` (AI 비용 약 $${job.dollars.toFixed(2)})` : ''}`)

  /** 자동 선택·단원 전체 */
  const pick = async () => {
    setError(null)
    setInfo(null)
    if (hasItems && !window.confirm('지금 목록을 새로 고른 문제로 바꿀까요? 제목·형식은 그대로 둡니다.')) return
    const req = request()
    setBusy(true)
    try {
      const r = await api.post<SelectResult>('/api/compose/select', req)
      let problems = await batch(r.problemIds)
      const warnings = [...r.warnings]
      let made = 0
      if (withVariants && problems.length > 0) {
        // 뽑은 문제 중 일부를 같은 자리의 변형 문제로 바꾼다(서로 다른 유형부터)
        const targets = pickForVariants(problems, variantCount)
        if (targets.length < variantCount) warnings.push(`변형할 수 있는 문제(정답 있음·확인 필요 아님)가 ${targets.length}개뿐입니다.`)
        const job = await runVariantJob(
          targets.map((p) => ({ problemId: p.id, count: 1 })),
          r.problemIds,
          showProgress,
        )
        const byOrigin = new Map(job.results.map((x) => [x.problemId, x.variantIds[0]]))
        const variantViews = await batch([...byOrigin.values()].filter((id): id is number => id != null))
        const viewById = new Map(variantViews.map((v) => [v.id, v]))
        problems = problems.map((p) => {
          const v = byOrigin.get(p.id)
          return v != null && viewById.has(v) ? viewById.get(v)! : p
        })
        made = variantViews.length
        warnings.push(...failureLines(job, (id) => `${problems.findIndex((p) => p.id === id) + 1}번 변형`))
      }
      onPicked(problems.map((p) => ({ problem: p })), req, r.simpleIds, warnings)
      setInfo(
        `${problems.length}문제를 골랐습니다(조건에 맞는 문제 ${r.candidates}개${r.simpleIds.length ? `, 단순 문제 ${r.simpleIds.length}개 뺌` : ''}${withVariants ? `, 변형 ${made}개` : ''}).`,
      )
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
      setProgress(null)
    }
  }

  /** 유형 변형 연습지: 유형마다 대표 문제 */
  const loadReps = async () => {
    setError(null)
    setBusy(true)
    try {
      const list = await api.post<Representative[]>('/api/compose/representatives', request())
      setReps(list)
      setChosen(Object.fromEntries(list.map((r) => [r.typeId, r.problemId])))
      const views = await batch(list.flatMap((r) => [r.problemId, ...r.alternatives]).slice(0, 200))
      setRepViews(Object.fromEntries(views.map((v) => [v.id, v])))
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
    }
  }

  const nextAlternative = (r: Representative) => {
    const all = [r.problemId, ...r.alternatives]
    const now = chosen[r.typeId] ?? r.problemId
    setChosen({ ...chosen, [r.typeId]: all[(all.indexOf(now) + 1) % all.length] })
  }

  const picks = (reps ?? []).filter((r) => chosen[r.typeId] != null)

  /** 고른 대표 문제마다 회차 수만큼 변형 → 회차별로 묶는다(사진의 "유사문제 1회·2회") */
  const makePractice = async () => {
    setError(null)
    setInfo(null)
    if (picks.length === 0) return
    if (hasItems && !window.confirm('지금 목록을 유형 변형 연습지로 바꿀까요? 제목·형식은 그대로 둡니다.')) return
    setBusy(true)
    try {
      const originIds = picks.map((r) => chosen[r.typeId]!)
      const job = await runVariantJob(
        originIds.map((id) => ({ problemId: id, count: rounds })),
        [],
        showProgress,
      )
      const variantIds = job.results.flatMap((x) => x.variantIds)
      const views = new Map((await batch([...originIds, ...variantIds])).map((v) => [v.id, v]))
      const label = (r: Representative) => (showLabels ? r.typeName : null)
      const entries: Entry[] = []
      if (withOriginals) {
        picks.forEach((r, i) => {
          const p = views.get(chosen[r.typeId]!)
          if (p) entries.push({ problem: p, sectionTitle: i === 0 ? '원본 문제' : null, typeLabel: label(r) })
        })
      }
      const warnings = failureLines(job, (id) => {
        const r = picks.find((x) => chosen[x.typeId] === id)
        return r ? `"${r.typeName}" 변형` : `${id}번 변형`
      })
      for (let round = 0; round < rounds; round++) {
        let first = true
        for (const r of picks) {
          const result = job.results.find((x) => x.problemId === chosen[r.typeId])
          const id = result?.variantIds[round]
          const p = id != null ? views.get(id) : undefined
          if (!p) continue
          entries.push({ problem: p, sectionTitle: first ? `유사문제 ${round + 1}회` : null, typeLabel: label(r) })
          first = false
        }
      }
      const made = entries.filter((e) => e.problem.originProblemId != null).length
      if (made < picks.length * rounds) warnings.unshift(`변형 ${picks.length * rounds}개 중 ${made}개를 만들었습니다.`)
      onPicked(entries, request(), [], warnings)
      const reused = job.results.reduce((a, x) => a + x.reused, 0)
      setInfo(`유형 ${picks.length}개 × ${rounds}회 연습지를 만들었습니다(변형 ${made}개, 그중 저장된 변형 다시 씀 ${reused}개${job.dollars > 0 ? `, AI 비용 약 $${job.dollars.toFixed(2)}` : ''}).`)
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
      setProgress(null)
    }
  }

  if (books.length === 0) {
    return (
      <section className="card">
        <h2>문제 고르기</h2>
        <p className="help">등록을 마친 책이 없습니다. 책 화면에서 교과서·문제집을 먼저 등록해 주세요.</p>
        {error && <div className="error">{error}</div>}
      </section>
    )
  }

  const grades = [...new Set(books.map((b) => b.grade))].sort()
  const unitBooks = scoped ? (base ? [base] : []) : ofGrade.filter((b) => bookIds.includes(b.id))
  const ready = bookIds.length > 0 && unitIds.length > 0 && (!scoped || baseBookId != null) && types.length > 0
  const firstLine = (p: ProblemView | undefined) =>
    p ? { __html: renderMarkdown(p.bodyMarkdown.split('\n')[0].slice(0, 90)) } : { __html: '' }

  return (
    <section className="card select-panel">
      <h2>문제 고르기</h2>
      <div className="row wrap">
        <strong>만들기 방식</strong>
        <label>
          <input type="radio" checked={mode === 'AUTO'} onChange={() => setMode('AUTO')} /> 자동 선택
        </label>
        <label>
          <input
            type="radio"
            checked={mode === 'UNIT_ALL'}
            onChange={() => {
              setMode('UNIT_ALL')
              setUnitIds([])
            }}
          />{' '}
          단원 전체
        </label>
        <label>
          <input type="radio" checked={mode === 'TYPE_PRACTICE'} onChange={() => setMode('TYPE_PRACTICE')} /> 유형 변형 연습지
        </label>
        <span className="grow" />
        <label>
          학년
          <select value={grade ?? ''} onChange={(e) => setGrade(Number(e.target.value))}>
            {grades.map((g) => (
              <option key={g} value={g}>
                중{g}
              </option>
            ))}
          </select>
        </label>
      </div>

      {scoped && (
        <div className="row wrap">
          <strong>기준 교과서</strong>
          <select value={baseBookId ?? ''} onChange={(e) => setBaseBookId(Number(e.target.value))}>
            {textbooks.map((b) => (
              <option key={b.id} value={b.id}>
                {b.title}
              </option>
            ))}
          </select>
          <span className="help">학교에서 쓰는 교과서. 이 책의 단원으로 시험 범위를 정합니다.</span>
        </div>
      )}

      <div className="row wrap">
        <strong>{scoped ? '문제를 가져올 교재' : '교재'}</strong>
        {ofGrade.map((b) => (
          <label key={b.id}>
            <input type="checkbox" checked={bookIds.includes(b.id)} onChange={() => setBookIds(toggle(bookIds, b.id))} /> {b.title}
            <span className="help"> {b.kind === 'TEXTBOOK' ? '교과서' : '문제집'}</span>
          </label>
        ))}
      </div>

      <div className="select-units">
        <strong>시험 범위(단원)</strong>
        {unitBooks.length === 0 && <span className="help"> 교재를 골라 주세요.</span>}
        {unitBooks.map((b) => (
          <div key={b.id} className="row wrap">
            {!scoped && <span className="help">{b.title}:</span>}
            {(units[b.id] ?? []).map((u) => (
              <label key={u.id}>
                <input type="checkbox" checked={unitIds.includes(u.id)} onChange={() => setUnitIds(toggle(unitIds, u.id))} /> {u.name}
              </label>
            ))}
          </div>
        ))}
      </div>

      <div className="row wrap">
        {mode === 'AUTO' && (
          <label>
            문항 수
            <input type="number" min={1} max={50} value={count} onChange={(e) => setCount(Math.max(1, Math.min(50, Number(e.target.value) || 1)))} />
          </label>
        )}
        <strong>형식</strong>
        {TYPES.map((t) => (
          <label key={t.value}>
            <input type="checkbox" checked={types.includes(t.value)} onChange={() => setTypes(toggle(types, t.value))} /> {t.label}
          </label>
        ))}
        {mode === 'AUTO' && (
          <>
            <label>
              <input type="checkbox" checked={useDifficulty} onChange={(e) => setUseDifficulty(e.target.checked)} /> 난이도 개수 정하기
            </label>
            {useDifficulty &&
              ['하', '중', '상'].map((l) => (
                <label key={l}>
                  {l}
                  <input
                    type="number"
                    className="narrow"
                    min={0}
                    max={50}
                    value={difficulty[l]}
                    onChange={(e) => setDifficulty({ ...difficulty, [l]: Math.max(0, Number(e.target.value) || 0) })}
                  />
                </label>
              ))}
            {useDifficulty && difficultySum !== count && <span className="warning-inline">합 {difficultySum} ≠ 문항 수 {count}</span>}
          </>
        )}
        {mode !== 'TYPE_PRACTICE' && (
          <>
            <label title="뽑은 문제 중 일부를 같은 유형의 변형 문제(숫자·상황을 바꾼 문제)로 바꿉니다">
              <input
                type="checkbox"
                checked={withVariants}
                onChange={(e) => {
                  setWithVariants(e.target.checked)
                  if (e.target.checked && mode === 'AUTO') setVariantCount(Math.max(1, Math.round(count * 0.25)))
                }}
              />{' '}
              변형 포함
            </label>
            {withVariants && (
              <label>
                변형
                <input type="number" className="narrow" min={1} max={50} value={variantCount} onChange={(e) => setVariantCount(Math.max(1, Math.min(50, Number(e.target.value) || 1)))} />
                문항
              </label>
            )}
          </>
        )}
      </div>

      {mode !== 'TYPE_PRACTICE' ? (
        <div className="row">
          <button className="primary" disabled={!ready || busy} onClick={pick}>
            {busy ? '고르는 중…' : mode === 'AUTO' ? '문제 고르기' : '단원 문제 모두 넣기'}
          </button>
          {!ready && <span className="help">교재와 시험 범위를 골라 주세요.</span>}
          {withVariants && <span className="help">새로 만드는 변형은 1개에 약 3~8센트, 1개에 20~40초 걸립니다(저장된 변형은 무료로 다시 씁니다).</span>}
          {info && <span className="ok">{info}</span>}
        </div>
      ) : (
        <div className="type-practice">
          <div className="row">
            <button disabled={!ready || busy} onClick={loadReps}>
              대표 문제 불러오기
            </button>
            {!ready && <span className="help">교재와 시험 범위를 골라 주세요.</span>}
          </div>
          {reps && reps.length === 0 && <p className="help">범위 안에 유형이 분류된 문제가 없습니다.</p>}
          {reps && reps.length > 0 && (
            <>
              <table className="rep-table">
                <thead>
                  <tr>
                    <th />
                    <th>유형</th>
                    <th>대표 문제</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {reps.map((r) => {
                    const id = chosen[r.typeId]
                    const p = repViews[id ?? r.problemId]
                    return (
                      <tr key={r.typeId} className={id == null ? 'off' : ''}>
                        <td>
                          <input
                            type="checkbox"
                            checked={id != null}
                            onChange={(e) => setChosen({ ...chosen, [r.typeId]: e.target.checked ? r.problemId : null })}
                          />
                        </td>
                        <td>
                          <div>{r.typeName}</div>
                          <div className="help">
                            {r.standardUnit} · 문제 {r.problems}개{r.representativeType ? ' · 대표 유형' : ''}
                          </div>
                        </td>
                        <td>
                          <span className="rendered compose-preview" dangerouslySetInnerHTML={firstLine(p)} />
                          <div>
                            {p?.textbook && <span className="help">{[p.textbook, p.page != null ? `${p.page}쪽` : null, p.originalNumber ? `${p.originalNumber}번` : null].filter(Boolean).join(' ')} </span>}
                            {r.hasFigure && <span className="badge" title="그림 속 숫자를 바꿔야 하는데 맞는 그림 틀이 없으면 변형하지 못할 수 있습니다">그림</span>}
                            {r.check && <span className="badge warning">확인 필요</span>}
                          </div>
                        </td>
                        <td>
                          {r.alternatives.length > 0 && id != null && (
                            <button onClick={() => nextAlternative(r)} title="같은 유형의 다른 문제를 대표 문제로">
                              다른 문제 보기
                            </button>
                          )}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
              <div className="row wrap">
                <label>
                  회차
                  <input type="number" className="narrow" min={1} max={5} value={rounds} onChange={(e) => setRounds(Math.max(1, Math.min(5, Number(e.target.value) || 1)))} />
                  회
                </label>
                <span className="help">
                  = 변형 {picks.length * rounds}문항(유형 {picks.length}개 × {rounds}회)
                </span>
                <label>
                  <input type="checkbox" checked={showLabels} onChange={(e) => setShowLabels(e.target.checked)} /> 문제 위에 유형 이름
                </label>
                <label>
                  <input type="checkbox" checked={withOriginals} onChange={(e) => setWithOriginals(e.target.checked)} /> 원본 문제도 앞에 넣기
                </label>
              </div>
              <div className="row">
                <button className="primary" disabled={busy || picks.length === 0 || picks.length * rounds > 100} onClick={makePractice}>
                  {busy ? '만드는 중…' : '연습지 만들기'}
                </button>
                <span className="help">새로 만드는 변형은 1개에 약 3~8센트입니다. 한 번 만든 변형은 저장해 두고 다음에 무료로 다시 씁니다.</span>
                {info && <span className="ok">{info}</span>}
              </div>
            </>
          )}
        </div>
      )}
      {progress && <div className="notice">{progress}</div>}
      {error && <div className="error">{error}</div>}
    </section>
  )
}
