import { useEffect, useState } from 'react'
import { api, ApiError } from '../../api/client'

interface KeyStatus {
  mathpixAppId: string | null
  mathpix: string | null
  llm: string | null
}

/**
 * 설정(설계서 7장): 지금은 API 키만. 키는 서버 PC에만 저장되고 화면에는 끝 4자리만 보인다.
 * 나머지(출판사 설정 목록, 사용량, 월 한도, 학원명, 형식 파일, 백업)는 뒤 단계에서 더한다.
 */
export default function SettingsPage() {
  const [status, setStatus] = useState<KeyStatus | null>(null)
  const [mathpixAppId, setMathpixAppId] = useState('')
  const [mathpixAppKey, setMathpixAppKey] = useState('')
  const [llmApiKey, setLlmApiKey] = useState('')
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    api.get<KeyStatus>('/api/settings/keys').then(setStatus).catch((e) => setError((e as ApiError).message))
  }, [])

  const save = async () => {
    try {
      setStatus(await api.put<KeyStatus>('/api/settings/keys', { mathpixAppId, mathpixAppKey, llmApiKey }))
      setMathpixAppId('')
      setMathpixAppKey('')
      setLlmApiKey('')
      setMessage('저장했습니다.')
      setError(null)
    } catch (e) {
      setError((e as ApiError).message)
      setMessage(null)
    }
  }

  return (
    <div className="page">
      <h1>설정</h1>
      <section className="card">
        <h2>API 키</h2>
        <p className="help">
          책을 등록할 때 PDF 변환(Mathpix)과 AI 분류·요약(Claude)에 씁니다. 키는 이 서버 PC에만 저장되고, 서버 PC에서만 바꿀 수 있습니다. 빈 칸은
          바꾸지 않습니다.
        </p>
        <table className="list">
          <tbody>
            <tr>
              <td>Mathpix 앱 ID</td>
              <td>{status?.mathpixAppId ?? <span className="warning-inline">없음</span>}</td>
              <td>
                <input value={mathpixAppId} onChange={(e) => setMathpixAppId(e.target.value)} placeholder="새 앱 ID" />
              </td>
            </tr>
            <tr>
              <td>Mathpix 키</td>
              <td>{status?.mathpix ?? <span className="warning-inline">없음</span>}</td>
              <td>
                <input type="password" value={mathpixAppKey} onChange={(e) => setMathpixAppKey(e.target.value)} placeholder="새 키" />
              </td>
            </tr>
            <tr>
              <td>Claude(AI) 키</td>
              <td>{status?.llm ?? <span className="warning-inline">없음(AI 분류·요약을 건너뜁니다)</span>}</td>
              <td>
                <input type="password" value={llmApiKey} onChange={(e) => setLlmApiKey(e.target.value)} placeholder="새 키" />
              </td>
            </tr>
          </tbody>
        </table>
        {message && <div className="ok">{message}</div>}
        {error && <div className="error">{error}</div>}
        <div className="row">
          <span className="spacer" />
          <button className="primary" onClick={save} disabled={!mathpixAppId && !mathpixAppKey && !llmApiKey}>
            저장
          </button>
        </div>
      </section>
    </div>
  )
}
