import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, ApiError, query } from '../api/client'
import { GRADES } from '../api/types'
import type { BatchSummary, BatchView, Estimate, FolderCheck, OcrStartResult, PathGuess, Skipped } from '../api/types'

/**
 * 사진 등록(설계서 7장). 서버 PC는 폴더 경로를 붙여넣고, 다른 PC는 폴더를 골라 올린다.
 * 폴더가 `문제사진\학년\교재명\등록폴더` 모양이면 학년·교재명을 미리 채운다. 등록한 뒤 예상 요금을 보고 글자 읽기(OCR)를 시작한다.
 */
export default function UploadPage() {
  const [mode, setMode] = useState<'path' | 'pick'>(isServerPc() ? 'path' : 'pick')
  const [batch, setBatch] = useState<BatchView | null>(null)

  return (
    <div className="page">
      <h1>사진 등록</h1>
      {batch ? (
        <AfterRegister batch={batch} onNew={() => setBatch(null)} />
      ) : (
        <>
          <div className="tabs">
            <button className={mode === 'path' ? 'tab active' : 'tab'} onClick={() => setMode('path')}>
              이 PC의 폴더 경로로 (서버 PC)
            </button>
            <button className={mode === 'pick' ? 'tab active' : 'tab'} onClick={() => setMode('pick')}>
              폴더를 골라 올리기
            </button>
          </div>
          {mode === 'path' ? <PathForm onDone={setBatch} /> : <PickForm onDone={setBatch} />}
        </>
      )}
      <RecentBatches />
    </div>
  )
}

function isServerPc(): boolean {
  return ['localhost', '127.0.0.1', '[::1]'].includes(window.location.hostname)
}

// ---------- 교재명·학년 ----------

function BookFields(props: {
  textbook: string
  grade: string
  similar: string | null
  onTextbook: (v: string) => void
  onGrade: (v: string) => void
  onSimilar: (v: string | null) => void
}) {
  const [options, setOptions] = useState<string[]>([])

  useEffect(() => {
    const t = setTimeout(() => {
      api.get<string[]>('/api/textbooks' + query({ q: props.textbook })).then(setOptions).catch(() => setOptions([]))
    }, 200)
    return () => clearTimeout(t)
  }, [props.textbook])

  const checkSimilar = () => {
    if (!props.textbook.trim()) return
    api
      .get<{ similar?: string }>('/api/textbooks/similar' + query({ name: props.textbook }))
      .then((r) => props.onSimilar(r.similar ?? null))
      .catch(() => undefined)
  }

  return (
    <div className="form-grid">
      <label>
        교재명
        <input
          list="textbooks"
          value={props.textbook}
          onChange={(e) => props.onTextbook(e.target.value)}
          onBlur={checkSimilar}
          placeholder="예: 쎈 중2-1"
        />
        <datalist id="textbooks">
          {options.map((o) => (
            <option key={o} value={o} />
          ))}
        </datalist>
      </label>
      <label>
        학년
        <select value={props.grade} onChange={(e) => props.onGrade(e.target.value)}>
          <option value="">고르세요</option>
          {GRADES.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>
      {props.similar && (
        <div className="notice">
          기존 교재 ‘{props.similar}’이 맞나요?{' '}
          <button
            onClick={() => {
              props.onTextbook(props.similar!)
              props.onSimilar(null)
            }}
          >
            예, 이 이름으로
          </button>{' '}
          <button onClick={() => props.onSimilar(null)}>아니요, 새 교재</button>
        </div>
      )}
    </div>
  )
}

function applyGuess(g: PathGuess, setTextbook: (v: string) => void, setGrade: (v: string) => void, setSimilar: (v: string | null) => void) {
  if (g.textbook) setTextbook(g.textbook)
  if (g.grade) setGrade(g.grade)
  setSimilar(g.similarTextbook)
}

// ---------- 서버 PC: 폴더 경로 ----------

function PathForm({ onDone }: { onDone: (b: BatchView) => void }) {
  const [path, setPath] = useState('')
  const [check, setCheck] = useState<FolderCheck | null>(null)
  const [textbook, setTextbook] = useState('')
  const [grade, setGrade] = useState('')
  const [similar, setSimilar] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const inspect = async () => {
    setError(null)
    setBusy(true)
    try {
      const c = await api.post<FolderCheck>('/api/batches/folder-check', { folderPath: path })
      setCheck(c)
      applyGuess(c.guess, setTextbook, setGrade, setSimilar)
    } catch (e) {
      setError((e as ApiError).message)
      setCheck(null)
    } finally {
      setBusy(false)
    }
  }

  const register = async () => {
    setError(null)
    setBusy(true)
    try {
      onDone(await api.post<BatchView>('/api/batches/folder', { folderPath: path, textbook, grade }))
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <p className="help">탐색기 주소 표시줄의 경로를 그대로 붙여넣으세요. 예: D:\문제사진\중2\쎈 중2-1\10월 1주</p>
      <div className="row">
        <input className="grow" value={path} onChange={(e) => setPath(e.target.value)} placeholder="폴더 경로" />
        <button onClick={inspect} disabled={!path.trim() || busy}>
          폴더 확인
        </button>
      </div>
      {error && <div className="error">{error}</div>}
      {check && (
        <>
          <p>
            사진 <strong>{check.images.length}장</strong>
            {check.skipped.length > 0 && <> · 등록하지 않는 파일 {check.skipped.length}개</>}
          </p>
          <SkippedList skipped={check.skipped} />
          <BookFields textbook={textbook} grade={grade} similar={similar} onTextbook={setTextbook} onGrade={setGrade} onSimilar={setSimilar} />
          <EstimateLine estimate={check.estimate} />
          <button className="primary" onClick={register} disabled={busy || check.images.length === 0 || !textbook.trim() || !grade}>
            사진 {check.images.length}장 등록
          </button>
        </>
      )}
    </section>
  )
}

// ---------- 다른 PC: 폴더 골라 올리기 ----------

function PickForm({ onDone }: { onDone: (b: BatchView) => void }) {
  const [files, setFiles] = useState<File[]>([])
  const [heic, setHeic] = useState(0)
  const [folderName, setFolderName] = useState('')
  const [textbook, setTextbook] = useState('')
  const [grade, setGrade] = useState('')
  const [similar, setSimilar] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const pick = async (list: FileList | null) => {
    setError(null)
    const all = Array.from(list ?? [])
    const images = all.filter((f) => /\.(jpe?g|png)$/i.test(f.name))
    setHeic(all.filter((f) => /\.(heic|heif)$/i.test(f.name)).length)
    setFiles(images)
    const first = all[0] as (File & { webkitRelativePath?: string }) | undefined
    const rel = first?.webkitRelativePath ?? ''
    const parts = rel.split('/')
    setFolderName(parts.length > 1 ? parts[parts.length - 2] : '')
    if (rel) {
      try {
        applyGuess(await api.get<PathGuess>('/api/batches/guess' + query({ relativePath: rel })), setTextbook, setGrade, setSimilar)
      } catch {
        // 규칙과 다르면 비워 둔다
      }
    }
  }

  const upload = async () => {
    setError(null)
    setBusy(true)
    const form = new FormData()
    files.forEach((f) => form.append('files', f, f.name))
    form.append('textbook', textbook)
    form.append('grade', grade)
    if (folderName) form.append('folderName', folderName)
    try {
      onDone(await api.post<BatchView>('/api/batches/upload', form))
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <p className="help">사진을 모아 둔 폴더를 고르세요. 폴더 안의 JPG·PNG 사진을 파일 이름 순서대로 등록합니다.</p>
      <input
        type="file"
        multiple
        // @ts-expect-error 폴더 선택(브라우저 표준 아님)
        webkitdirectory=""
        onChange={(e) => pick(e.target.files)}
      />
      {heic > 0 && (
        <div className="warning">
          아이폰 HEIC 사진 {heic}장은 받을 수 없습니다. 카메라 설정을 JPG(높은 호환성)로 바꿔 다시 찍어 주세요.
        </div>
      )}
      {files.length > 0 && (
        <>
          <p>
            사진 <strong>{files.length}장</strong> {folderName && <>· 폴더 ‘{folderName}’</>}
          </p>
          <BookFields textbook={textbook} grade={grade} similar={similar} onTextbook={setTextbook} onGrade={setGrade} onSimilar={setSimilar} />
          <button className="primary" onClick={upload} disabled={busy || !textbook.trim() || !grade}>
            {busy ? '올리는 중…' : `사진 ${files.length}장 올리기`}
          </button>
        </>
      )}
      {error && <div className="error">{error}</div>}
    </section>
  )
}

// ---------- 등록 뒤: OCR 시작 ----------

function AfterRegister({ batch, onNew }: { batch: BatchView; onNew: () => void }) {
  const [result, setResult] = useState<OcrStartResult | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const start = async () => {
    setError(null)
    setBusy(true)
    try {
      setResult(await startOcr(batch.id))
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <h2>
        {batch.textbook} · {batch.grade} — 사진 {batch.images.length}장 등록됨
      </h2>
      <SkippedList skipped={batch.skipped} />
      <EstimateLine estimate={batch.estimate} />
      {!result?.started && (
        <button className="primary" onClick={start} disabled={busy || batch.estimate.newImages === 0}>
          글자 읽기 시작
        </button>
      )}
      {result && <p className={result.started ? 'ok' : 'notice'}>{result.message}</p>}
      {error && <div className="error">{error}</div>}
      <div className="row">
        <Link to="/jobs">작업 현황 보기</Link>
        <Link to={`/review/split/${batch.id}`}>나누기로 가기</Link>
        <button onClick={onNew}>다른 사진 등록</button>
      </div>
    </section>
  )
}

/**
 * 글자 읽기 시작. 이번 달 예상 요금이 월 한도를 넘게 되면 확인 창을 띄우고(설계서 5장 1단계),
 * 취소하면 등록만 남는다(최근 등록 목록에서 나중에 시작할 수 있다).
 */
async function startOcr(batchId: number): Promise<OcrStartResult> {
  const r = await api.post<OcrStartResult>(`/api/batches/${batchId}/ocr`, { confirmOverLimit: false })
  if (!r.needsConfirm) return r
  if (window.confirm(r.message)) {
    return api.post<OcrStartResult>(`/api/batches/${batchId}/ocr`, { confirmOverLimit: true })
  }
  return { ...r, message: '글자 읽기를 시작하지 않았습니다. 등록은 남아 있어 최근 등록 목록에서 나중에 시작할 수 있습니다.' }
}

function SkippedList({ skipped }: { skipped: Skipped[] }) {
  if (skipped.length === 0) return null
  return (
    <details className="skipped">
      <summary>등록하지 않는 파일 {skipped.length}개</summary>
      <ul>
        {skipped.map((s) => (
          <li key={s.name}>
            {s.name}: {s.reason}
          </li>
        ))}
      </ul>
    </details>
  )
}

export function EstimateLine({ estimate }: { estimate: Estimate }) {
  if (estimate.newImages === 0) return null
  return (
    <p className={estimate.overLimit ? 'warning' : 'help'}>
      예상 요금 약 ${estimate.estimatedUsd} (이번 달 지금까지 약 ${estimate.monthUsd}
      {estimate.limitUsd != null && <>, 월 한도 ${estimate.limitUsd}</>})
      {estimate.overLimit && ' — 월 한도를 넘게 됩니다'}
    </p>
  )
}

function RecentBatches() {
  const [list, setList] = useState<BatchSummary[]>([])
  const [message, setMessage] = useState<string | null>(null)
  const reload = () => api.get<BatchSummary[]>('/api/batches').then(setList).catch(() => setList([]))
  useEffect(() => {
    reload()
  }, [])
  const start = async (b: BatchSummary) => {
    try {
      setMessage((await startOcr(b.id)).message)
      reload()
    } catch (e) {
      setMessage((e as ApiError).message)
    }
  }
  if (list.length === 0) return null
  return (
    <section className="card">
      <h2>최근 등록</h2>
      {message && <p className="notice">{message}</p>}
      <table className="list">
        <thead>
          <tr>
            <th>교재</th>
            <th>학년</th>
            <th>폴더</th>
            <th>사진</th>
            <th>글자 읽기</th>
            <th>나누기 확정</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {list.map((b) => (
            <tr key={b.id}>
              <td>{b.textbook}</td>
              <td>{b.grade}</td>
              <td>{b.folderName ?? ''}</td>
              <td>{b.images}</td>
              <td>
                {b.ocrDone}/{b.images}
                {b.ocrFailed > 0 && <span className="error-text"> (실패 {b.ocrFailed})</span>}
              </td>
              <td>
                {b.splitConfirmed}/{b.images}
              </td>
              <td>
                {b.ocrNotStarted > 0 ? (
                  <button onClick={() => start(b)}>글자 읽기 시작({b.ocrNotStarted}장)</button>
                ) : (
                  <Link to={`/review/split/${b.id}`}>나누기</Link>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  )
}
