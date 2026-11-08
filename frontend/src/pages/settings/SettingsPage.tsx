import { useEffect, useState } from 'react'
import { api, ApiError } from '../../api/client'
import type { TemplateView } from '../../api/types'

interface KeyStatus {
  mathpixAppId: string | null
  mathpix: string | null
  llm: string | null
  /** 서버 PC(노트북)에서 열었는지. 다른 PC에서는 키가 있는지만 보이고 바꿀 수 없다 */
  local: boolean
}

interface General {
  academyName: string
  monthLimitWon: number | null
}

interface KeyTest {
  mathpix: { ok: boolean; message: string }
  llm: { ok: boolean; message: string }
}

/**
 * 설정(설계서 7장, 6-3): 학원 이름, 월 사용 한도, API 키(연결 시험), 형식 파일.
 * 키·학원 이름·한도는 서버 PC(노트북)에서만 바꾼다. 다른 PC에서는 키가 있는지만 보인다.
 */
export default function SettingsPage() {
  const [status, setStatus] = useState<KeyStatus | null>(null)
  const [general, setGeneral] = useState<General | null>(null)
  const [templates, setTemplates] = useState<TemplateView[]>([])
  const [error, setError] = useState<string | null>(null)

  const reload = () => {
    api.get<KeyStatus>('/api/settings/keys').then(setStatus).catch((e) => setError((e as ApiError).message))
    api.get<General>('/api/settings/general').then(setGeneral).catch((e) => setError((e as ApiError).message))
    api.get<TemplateView[]>('/api/templates').then(setTemplates).catch((e) => setError((e as ApiError).message))
  }
  useEffect(reload, [])

  const local = status?.local ?? false
  return (
    <div className="page settings-page">
      <h1>설정</h1>
      {error && <div className="error">{error}</div>}
      {status && !local && (
        <div className="notice">
          이 PC에서는 설정을 볼 수만 있습니다. 학원 이름·한도·키는 프로그램이 설치된 노트북에서 바꿔 주세요.
        </div>
      )}
      {general && <GeneralSection general={general} local={local} onSaved={setGeneral} />}
      {status && <KeySection status={status} onSaved={setStatus} />}
      <TemplateSection templates={templates} onUploaded={reload} />
    </div>
  )
}

function GeneralSection({ general, local, onSaved }: { general: General; local: boolean; onSaved: (g: General) => void }) {
  const [name, setName] = useState(general.academyName)
  const [limit, setLimit] = useState(general.monthLimitWon ? String(general.monthLimitWon) : '')
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const save = async () => {
    const won = limit.trim() === '' ? null : Number(limit.replace(/[,\s원]/g, ''))
    if (won !== null && (!Number.isFinite(won) || won < 0)) {
      setError('한도는 숫자(원)로 적어 주세요. 비우면 한도가 없습니다.')
      return
    }
    try {
      const g = await api.put<General>('/api/settings/general', { academyName: name, monthLimitWon: won })
      onSaved(g)
      setMessage('저장했습니다.')
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
      setMessage(null)
    }
  }

  return (
    <section className="card">
      <h2>학원 이름과 월 사용 한도</h2>
      <div className="form-grid">
        <label className="grow">
          학원 이름 <span className="help">시험지 머리말에 들어갑니다</span>
          <input value={name} onChange={(e) => setName(e.target.value)} disabled={!local} />
        </label>
        <label>
          한 달 사용 한도(원) <span className="help">비우면 한도 없음</span>
          <input value={limit} onChange={(e) => setLimit(e.target.value)} placeholder="예: 30000" disabled={!local} inputMode="numeric" />
        </label>
      </div>
      <p className="help">
        이번 달 사용 요금(AI + 글자 읽기 어림값)이 한도에 닿으면 책 등록의 글자 읽기, AI 분류·확인·변형을 새로 시작하지 않고 알려 줍니다. 시험지
        만들기(Word)는 계속할 수 있습니다. 계속하려면 한도를 올리거나 비워 주세요. 지금까지 쓴 요금은 ‘사용 요금’ 화면에서 봅니다.
      </p>
      {message && <div className="ok">{message}</div>}
      {error && <div className="error">{error}</div>}
      {local && (
        <div className="row">
          <span className="spacer" />
          <button className="primary" onClick={save}>
            저장
          </button>
        </div>
      )}
    </section>
  )
}

function KeySection({ status, onSaved }: { status: KeyStatus; onSaved: (s: KeyStatus) => void }) {
  const [mathpixAppId, setMathpixAppId] = useState('')
  const [mathpixAppKey, setMathpixAppKey] = useState('')
  const [llmApiKey, setLlmApiKey] = useState('')
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [test, setTest] = useState<KeyTest | null>(null)
  const [testing, setTesting] = useState(false)

  const save = async () => {
    try {
      onSaved(await api.put<KeyStatus>('/api/settings/keys', { mathpixAppId, mathpixAppKey, llmApiKey }))
      setMathpixAppId('')
      setMathpixAppKey('')
      setLlmApiKey('')
      setMessage('저장했습니다. 아래 ‘연결 시험’으로 키가 맞는지 확인해 보세요.')
      setError(null)
      setTest(null)
    } catch (e) {
      setError((e as ApiError).message)
      setMessage(null)
    }
  }

  const runTest = async () => {
    setTesting(true)
    try {
      setTest(await api.post<KeyTest>('/api/settings/keys/test'))
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
    } finally {
      setTesting(false)
    }
  }

  const none = (what: string) => <span className="warning-inline">없음{what}</span>
  return (
    <section className="card">
      <h2>API 키</h2>
      <p className="help">
        책 PDF 글자 읽기(Mathpix)와 AI 분류·해설·확인(Claude)에 씁니다. 결제 계정을 바꿀 때는 새 키를 넣고 저장한 뒤 연결 시험을 누르세요. 키는
        노트북에만 저장되고 화면에는 끝 4자리만 보입니다. 빈 칸은 바꾸지 않습니다.
      </p>
      <table className="list">
        <tbody>
          <tr>
            <td>Mathpix 앱 ID</td>
            <td>{status.mathpixAppId ?? none('')}</td>
            {status.local && (
              <td>
                <input value={mathpixAppId} onChange={(e) => setMathpixAppId(e.target.value)} placeholder="새 앱 ID" />
              </td>
            )}
          </tr>
          <tr>
            <td>Mathpix 키</td>
            <td>{status.mathpix ?? none('(책을 새로 등록할 수 없습니다)')}</td>
            {status.local && (
              <td>
                <input type="password" value={mathpixAppKey} onChange={(e) => setMathpixAppKey(e.target.value)} placeholder="새 키" />
              </td>
            )}
          </tr>
          <tr>
            <td>Claude(AI) 키</td>
            <td>{status.llm ?? none('(AI 분류·해설·확인을 건너뜁니다)')}</td>
            {status.local && (
              <td>
                <input type="password" value={llmApiKey} onChange={(e) => setLlmApiKey(e.target.value)} placeholder="새 키" />
              </td>
            )}
          </tr>
        </tbody>
      </table>
      {test && (
        <ul className="key-test">
          <li className={test.mathpix.ok ? 'ok-text' : 'error-text'}>Mathpix: {test.mathpix.message}</li>
          <li className={test.llm.ok ? 'ok-text' : 'error-text'}>AI(Claude): {test.llm.message}</li>
        </ul>
      )}
      {message && <div className="ok">{message}</div>}
      {error && <div className="error">{error}</div>}
      {status.local && (
        <div className="row">
          <span className="spacer" />
          <button onClick={runTest} disabled={testing} title="돈이 들지 않는 확인 요청으로 키가 맞는지만 봅니다">
            {testing ? '시험하는 중…' : '연결 시험'}
          </button>
          <button className="primary" onClick={save} disabled={!mathpixAppId && !mathpixAppKey && !llmApiKey}>
            저장
          </button>
        </div>
      )}
    </section>
  )
}

function TemplateSection({ templates, onUploaded }: { templates: TemplateView[]; onUploaded: () => void }) {
  const [file, setFile] = useState<File | null>(null)
  const [name, setName] = useState('')
  const [baseId, setBaseId] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const builtIn = templates.filter((t) => t.builtIn)
  const base = baseId ?? builtIn[0]?.id ?? null

  const upload = async () => {
    if (!file || !name.trim() || base == null) return
    setBusy(true)
    try {
      const form = new FormData()
      form.append('file', file)
      form.append('name', name.trim())
      form.append('baseId', String(base))
      const r = await fetch('/api/templates', { method: 'POST', body: form })
      const body = await r.json()
      if (!r.ok) throw new Error(body.message ?? '올리지 못했습니다.')
      const warnings: string[] = body.warnings ?? []
      setMessage(`‘${body.template.name}’ 형식을 올렸습니다.${warnings.length ? ` 참고: ${warnings.join(' / ')}` : ''}`)
      setError(null)
      setFile(null)
      setName('')
      onUploaded()
    } catch (e) {
      setError((e as Error).message)
      setMessage(null)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card">
      <h2>형식 파일</h2>
      <p className="help">
        시험지 모양(글꼴, 머리말, 학원 로고)을 정하는 Word 파일입니다. 만드는 방법은 ‘형식 파일 만들기’ 안내를 따르세요. 올릴 때 필요한 스타일과 빈칸이
        있는지 검사하고, 단 수·풀이 공간은 고른 기본 형식을 따릅니다.
      </p>
      <table className="list">
        <tbody>
          {templates.map((t) => (
            <tr key={t.id}>
              <td>{t.name}</td>
              <td className="help">
                {t.columnCount}단 · {t.builtIn ? '기본 형식' : '올린 형식'}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="form-grid">
        <label className="grow">
          새 형식 이름
          <input value={name} onChange={(e) => setName(e.target.value)} placeholder="예: 우리 학원 내신형" />
        </label>
        <label>
          배치는 이 형식과 같게
          <select value={base ?? ''} onChange={(e) => setBaseId(Number(e.target.value))}>
            {builtIn.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Word 파일(.docx)
          <input type="file" accept=".docx" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
        </label>
      </div>
      {message && <div className="ok">{message}</div>}
      {error && <div className="error">{error}</div>}
      <div className="row">
        <span className="spacer" />
        <button className="primary" onClick={upload} disabled={busy || !file || !name.trim() || base == null}>
          {busy ? '검사하는 중…' : '올리기'}
        </button>
      </div>
    </section>
  )
}
