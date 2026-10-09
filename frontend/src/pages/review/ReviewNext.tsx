import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { api } from '../../api/client'

/** /review: 다음 검수 대기 문제로 */
export default function ReviewNext() {
  const navigate = useNavigate()
  const [empty, setEmpty] = useState(false)
  useEffect(() => {
    api
      .get<{ id: number | null }>('/api/review/next')
      .then((r) => (r.id ? navigate(`/review/problem/${r.id}`, { replace: true }) : setEmpty(true)))
      .catch(() => setEmpty(true))
  }, [navigate])
  return (
    <div className="page">
      {empty ? (
        <p>
          검수할 문제가 없습니다. <Link to="/jobs">작업 현황</Link>에서 나누기 대기를 확인해 주세요.
        </p>
      ) : (
        '다음 문제를 찾는 중…'
      )}
    </div>
  )
}
