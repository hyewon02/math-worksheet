import { useCallback, useEffect, useState } from 'react'
import { api, ApiError } from '../api/client'
import type { TrashItem } from '../api/types'

/** 휴지통(설계서 7장, 서버 PC 전용): 지운 문제 목록과 복구. 지운 지 30일이 지나면 실제로 지워진다 */
export default function TrashPage() {
  const [list, setList] = useState<TrashItem[]>([])
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    api.get<TrashItem[]>('/api/trash').then(setList).catch((e) => setError((e as ApiError).message))
  }, [])

  useEffect(load, [load])

  const restore = async (id: number) => {
    try {
      await api.post(`/api/problems/${id}/restore`)
      load()
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  return (
    <div className="page">
      <h1>휴지통</h1>
      <p className="help">지운 문제는 30일 뒤 실제로 지워집니다. 이미 만든 문제지에는 그대로 남아 있습니다.</p>
      {error && <div className="error">{error}</div>}
      {!error && list.length === 0 && <p className="help">휴지통이 비어 있습니다.</p>}
      {list.length > 0 && (
        <table className="list">
          <thead>
            <tr>
              <th>문제</th>
              <th>내용</th>
              <th>지운 날</th>
              <th>완전히 지워지는 날</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {list.map((t) => (
              <tr key={t.id}>
                <td>
                  {t.textbook} {t.originalNumber && `${t.originalNumber}번`}
                </td>
                <td className="help">{t.preview}</td>
                <td>{t.deletedAt.slice(0, 10)}</td>
                <td>{t.purgeAt.slice(0, 10)}</td>
                <td>
                  <button onClick={() => restore(t.id)}>되살리기</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}
