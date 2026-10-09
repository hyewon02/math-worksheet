import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api, ApiError } from '../../api/client'
import type { WorksheetSummary, WorksheetView } from '../../api/types'
import { fromWorksheet } from './draft'
import { useDraft } from './useDraft'

/**
 * 저장된 문제지(설계서 7장): 다시 열어 문제와 순서를 바꾸고 새로 내려받거나, 복제해 새 문제지의 출발점으로 쓴다.
 * 담은 뒤 수정된 문제가 있으면 개수를 보여준다(열면 "최신으로 갱신").
 */
export default function WorksheetsPage() {
  const [list, setList] = useState<WorksheetSummary[]>([])
  const [error, setError] = useState<string | null>(null)
  const [draft, setDraft] = useDraft()
  const navigate = useNavigate()

  useEffect(() => {
    api.get<WorksheetSummary[]>('/api/worksheets').then(setList).catch((e) => setError((e as ApiError).message))
  }, [])

  const open = (w: WorksheetView) => {
    setDraft(fromWorksheet(w))
    navigate('/compose')
  }

  const confirmLeave = () =>
    draft.items.length === 0 ||
    draft.worksheetId != null ||
    window.confirm('문제지 만들기에 저장하지 않은 목록이 있습니다. 비우고 열까요?')

  const openById = (id: number) => {
    if (confirmLeave()) navigate(`/compose?worksheet=${id}`)
  }

  const duplicate = async (id: number) => {
    if (!confirmLeave()) return
    try {
      open(await api.post<WorksheetView>(`/api/worksheets/${id}/duplicate`))
    } catch (e) {
      setError((e as ApiError).message)
    }
  }

  return (
    <div className="page">
      <h1>저장된 문제지</h1>
      {error && <div className="error">{error}</div>}
      {list.length === 0 ? (
        <p className="help">아직 저장한 문제지가 없습니다.</p>
      ) : (
        <table className="list">
          <thead>
            <tr>
              <th>번호</th>
              <th>제목</th>
              <th>날짜</th>
              <th>형식</th>
              <th>문제</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {list.map((w) => (
              <tr key={w.id}>
                <td>{w.number}</td>
                <td>
                  {w.title}
                  {w.outdatedCount > 0 && <span className="notice-inline"> · 수정된 문제 {w.outdatedCount}개</span>}
                </td>
                <td>{w.date}</td>
                <td>{w.templateName}</td>
                <td>{w.itemCount}</td>
                <td className="row">
                  <button onClick={() => openById(w.id)}>열기</button>
                  <button onClick={() => duplicate(w.id)} title="이 문제지를 바탕으로 새 문제지를 만듭니다">
                    복제
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}
