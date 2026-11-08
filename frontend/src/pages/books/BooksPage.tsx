import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api, ApiError } from '../../api/client'
import { FILE_KIND_LABEL, STATE_LABEL, isWorking, needsTeacher } from './books'
import type { BookRow, FileKind } from './books'

/**
 * 책 목록과 책 올리기(설계서 7장). 올리면 바로 그 책의 등록 화면(단원 표)으로 간다.
 */
export default function BooksPage() {
  const [books, setBooks] = useState<BookRow[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [adding, setAdding] = useState(false)

  const load = useCallback(() => {
    api.get<BookRow[]>('/api/books').then(setBooks).catch((e) => setError((e as ApiError).message))
  }, [])

  useEffect(() => {
    load()
  }, [load])

  // 변환·분석 중인 책이 있으면 몇 초마다 다시 읽는다
  useEffect(() => {
    if (!books?.some((b) => isWorking(b.state))) return
    const t = setInterval(load, 3000)
    return () => clearInterval(t)
  }, [books, load])

  return (
    <div className="page">
      <div className="row">
        <h1 className="grow">책</h1>
        <button className="primary" onClick={() => setAdding(true)}>
          책 올리기
        </button>
      </div>
      <p className="help">교과서·문제집 PDF와 정답 PDF를 올리면 문제를 나누고 정답을 찾아 문제은행에 넣습니다. 중간에 몇 번 확인을 부탁드립니다.</p>
      {error && <div className="error">{error}</div>}
      {books && books.length === 0 && <div className="card">아직 등록한 책이 없습니다.</div>}
      {books && books.length > 0 && (
        <table className="list card">
          <thead>
            <tr>
              <th>교재</th>
              <th>출판사</th>
              <th>학년</th>
              <th>등록 상태</th>
              <th>문제</th>
              <th>확인 필요</th>
            </tr>
          </thead>
          <tbody>
            {books.map((b) => (
              <tr key={b.id}>
                <td>
                  <Link to={`/books/${b.id}`}>{b.title}</Link> <span className="badge">{b.kind === 'TEXTBOOK' ? '교과서' : '문제집'}</span>
                </td>
                <td>{b.publisher}</td>
                <td>
                  중{b.grade}
                  {b.semester ? `-${b.semester}` : ''}
                </td>
                <td>
                  {b.state ? STATE_LABEL[b.state] : '-'}
                  {needsTeacher(b.state) && b.state !== 'FAILED' && <span className="warning-inline"> · 확인해 주세요</span>}
                  {isWorking(b.state) && (
                    <div className="progress" style={{ width: 120 }}>
                      <div className="progress-bar" style={{ width: `${b.progress}%` }} />
                    </div>
                  )}
                </td>
                <td>{b.problems}</td>
                <td>{b.checkCount > 0 ? <span className="warning-inline">{b.checkCount}</span> : 0}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {adding && <UploadDialog onClose={() => setAdding(false)} />}
    </div>
  )
}

interface Picked {
  file: File
  kind: FileKind
  answerFrom: string
  answerTo: string
}

function UploadDialog(p: { onClose: () => void }) {
  const navigate = useNavigate()
  const [title, setTitle] = useState('')
  const [kind, setKind] = useState<'TEXTBOOK' | 'WORKBOOK'>('TEXTBOOK')
  const [publisher, setPublisher] = useState('')
  const [grade, setGrade] = useState('1')
  const [semester, setSemester] = useState('1')
  const [files, setFiles] = useState<Picked[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const pick = (list: FileList | null) => {
    if (!list) return
    const added = Array.from(list).map((f) => ({
      file: f,
      // 파일 이름에 "정답"·"해설"이 들어 있으면 정답 파일로 미리 고른다
      kind: (/정답|해설/.test(f.name) ? 'ANSWER' : 'PROBLEM') as FileKind,
      answerFrom: '',
      answerTo: '',
    }))
    setFiles([...files, ...added])
  }

  const submit = async () => {
    const form = new FormData()
    form.append('title', title)
    form.append('kind', kind)
    form.append('publisher', publisher)
    form.append('grade', grade)
    if (kind === 'WORKBOOK') form.append('semester', semester)
    for (const f of files) {
      form.append('files', f.file)
      form.append('kinds', f.kind)
      // 정답 쪽(같은 파일 뒤쪽에 정답이 있을 때)은 그런 파일이 있을 때만 보낸다. 0은 없음
      if (files.some((x) => x.kind === 'BOTH')) {
        form.append('answerFrom', f.kind === 'BOTH' ? String(Number(f.answerFrom) || 0) : '0')
        form.append('answerTo', f.kind === 'BOTH' ? String(Number(f.answerTo) || 0) : '0')
      }
    }
    setBusy(true)
    try {
      const r = await api.post<{ id: number }>('/api/books', form)
      navigate(`/books/${r.id}`)
    } catch (e) {
      setError((e as ApiError).message)
      setBusy(false)
    }
  }

  return (
    <div className="dialog-backdrop">
      <div className="dialog">
        <h2>책 올리기</h2>
        <div className="form-grid">
          <label>
            교재 이름 <input value={title} onChange={(e) => setTitle(e.target.value)} placeholder="예: 출판사 B 수학 1" />
          </label>
          <label>
            종류
            <select value={kind} onChange={(e) => setKind(e.target.value as 'TEXTBOOK' | 'WORKBOOK')}>
              <option value="TEXTBOOK">교과서</option>
              <option value="WORKBOOK">문제집</option>
            </select>
          </label>
          <label>
            출판사 <input value={publisher} onChange={(e) => setPublisher(e.target.value)} placeholder="예: 출판사 B" />
          </label>
          <label>
            학년
            <select value={grade} onChange={(e) => setGrade(e.target.value)}>
              <option value="1">중1</option>
              <option value="2">중2</option>
              <option value="3">중3</option>
            </select>
          </label>
          {kind === 'WORKBOOK' && (
            <label>
              학기
              <select value={semester} onChange={(e) => setSemester(e.target.value)}>
                <option value="1">1학기</option>
                <option value="2">2학기</option>
              </select>
            </label>
          )}
        </div>
        <p className="help">PDF는 책 전체 한 파일이어도, 단원별 여러 파일이어도 됩니다. 정답 PDF도 함께 올려 주세요.</p>
        <input type="file" accept="application/pdf" multiple onChange={(e) => pick(e.target.files)} />
        {files.length > 0 && (
          <table className="list">
            <tbody>
              {files.map((f, i) => (
                <tr key={i}>
                  <td>{f.file.name}</td>
                  <td>
                    <select
                      value={f.kind}
                      onChange={(e) => setFiles(files.map((x, j) => (j === i ? { ...x, kind: e.target.value as FileKind } : x)))}
                    >
                      {(Object.keys(FILE_KIND_LABEL) as FileKind[]).map((k) => (
                        <option key={k} value={k}>
                          {FILE_KIND_LABEL[k]}
                        </option>
                      ))}
                    </select>
                    {f.kind === 'BOTH' && (
                      <span>
                        {' '}정답 쪽{' '}
                        <input className="narrow" value={f.answerFrom} onChange={(e) => setFiles(files.map((x, j) => (j === i ? { ...x, answerFrom: e.target.value } : x)))} />
                        ~
                        <input className="narrow" value={f.answerTo} onChange={(e) => setFiles(files.map((x, j) => (j === i ? { ...x, answerTo: e.target.value } : x)))} />
                      </span>
                    )}
                  </td>
                  <td>
                    <button className="link" onClick={() => setFiles(files.filter((_, j) => j !== i))}>
                      빼기
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {error && <div className="error">{error}</div>}
        <div className="row">
          <span className="spacer" />
          <button onClick={p.onClose} disabled={busy}>
            닫기
          </button>
          <button className="primary" onClick={submit} disabled={busy || !title.trim() || files.length === 0}>
            {busy ? '올리는 중…' : '올리기'}
          </button>
        </div>
      </div>
    </div>
  )
}
