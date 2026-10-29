import { useEffect, useMemo, useState } from 'react'
import { api, ApiError } from '../../api/client'
import type { ComposeMode, ProblemType, ProblemView, SelectRequest, SelectResult } from '../../api/types'
import type { BookDetail, BookRow } from '../books/books'

const TYPES: { value: ProblemType; label: string }[] = [
  { value: 'CHOICE', label: '객관식' },
  { value: 'SHORT', label: '단답형' },
  { value: 'ESSAY', label: '서술형' },
]

type Units = { id: number; name: string }[]

interface Props {
  /** 고른 문제(순서대로), 조건, 뺀 단순 문제 */
  onPicked: (problems: ProblemView[], request: SelectRequest, simpleIds: number[], warnings: string[]) => void
  hasItems: boolean
}

/**
 * 문제 고르기(설계서 5장 B·7장): 만들기 방식 → 교재·시험 범위 → 문항 수·형식·난이도. 고르는 규칙은 서버가 한다.
 * 자동 선택은 기준 교과서의 단원으로 범위를 정하고, 고른 교재에서 같은 범위의 문제를 가져온다.
 */
export default function SelectPanel({ onPicked, hasItems }: Props) {
  const [books, setBooks] = useState<BookRow[]>([])
  const [units, setUnits] = useState<Record<number, Units>>({})
  const [mode, setMode] = useState<ComposeMode>('AUTO')
  const [grade, setGrade] = useState<number | null>(null)
  const [baseBookId, setBaseBookId] = useState<number | null>(null)
  const [bookIds, setBookIds] = useState<number[]>([])
  const [unitIds, setUnitIds] = useState<number[]>([])
  const [count, setCount] = useState(20)
  const [types, setTypes] = useState<ProblemType[]>(['CHOICE', 'SHORT', 'ESSAY'])
  const [useDifficulty, setUseDifficulty] = useState(false)
  const [difficulty, setDifficulty] = useState<Record<string, number>>({ 하: 6, 중: 10, 상: 4 })
  const [busy, setBusy] = useState(false)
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

  // 학년이 바뀌면 기준 교과서·교재를 다시 정한다: 기준 교과서와 문제집은 체크, 다른 출판사 교과서는 빼 둔다
  useEffect(() => {
    const first = textbooks[0]?.id ?? null
    setBaseBookId(first)
    setUnitIds([])
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [grade, books])

  useEffect(() => {
    setBookIds(ofGrade.filter((b) => b.kind === 'WORKBOOK' || b.id === baseBookId).map((b) => b.id))
    if (mode === 'AUTO') setUnitIds([])
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [baseBookId])

  // 단원 목록은 필요한 책만 불러온다
  const needUnits = mode === 'AUTO' ? (baseBookId ? [baseBookId] : []) : bookIds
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

  const pick = async () => {
    setError(null)
    setInfo(null)
    if (hasItems && !window.confirm('지금 목록을 새로 고른 문제로 바꿀까요? 제목·형식은 그대로 둡니다.')) return
    const request: SelectRequest = {
      mode,
      baseBookId: mode === 'AUTO' ? baseBookId : null,
      unitIds,
      bookIds,
      count: mode === 'AUTO' ? count : null,
      types: types.length === 3 ? null : types,
      difficulty: mode === 'AUTO' && useDifficulty ? difficulty : null,
      bookCounts: null,
      seed: Math.floor(Math.random() * 1_000_000_000),
    }
    setBusy(true)
    try {
      const r = await api.post<SelectResult>('/api/compose/select', request)
      const problems = r.problemIds.length ? await api.get<ProblemView[]>(`/api/problems/batch?ids=${r.problemIds.join(',')}`) : []
      onPicked(problems, request, r.simpleIds, r.warnings)
      setInfo(`${problems.length}문제를 골랐습니다(조건에 맞는 문제 ${r.candidates}개${r.simpleIds.length ? `, 단순 문제 ${r.simpleIds.length}개 뺌` : ''}).`)
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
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
  const unitBooks = mode === 'AUTO' ? (base ? [base] : []) : ofGrade.filter((b) => bookIds.includes(b.id))
  const ready = bookIds.length > 0 && unitIds.length > 0 && (mode === 'UNIT_ALL' || baseBookId != null) && types.length > 0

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
        <label className="disabled" title="변형 문제 만들기와 함께 준비 중입니다">
          <input type="radio" disabled /> 유형 변형 연습지(준비 중)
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

      {mode === 'AUTO' && (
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
        <strong>{mode === 'AUTO' ? '문제를 가져올 교재' : '교재'}</strong>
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
            {mode === 'UNIT_ALL' && <span className="help">{b.title}:</span>}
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
        <label className="disabled" title="변형 문제 만들기와 함께 준비 중입니다">
          <input type="checkbox" disabled /> 변형 포함(준비 중)
        </label>
      </div>

      <div className="row">
        <button className="primary" disabled={!ready || busy} onClick={pick}>
          {busy ? '고르는 중…' : mode === 'AUTO' ? '문제 고르기' : '단원 문제 모두 넣기'}
        </button>
        {!ready && <span className="help">교재와 시험 범위를 골라 주세요.</span>}
        {info && <span className="ok">{info}</span>}
      </div>
      {error && <div className="error">{error}</div>}
    </section>
  )
}
