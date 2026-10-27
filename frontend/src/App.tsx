import { lazy, Suspense, useEffect, useState } from 'react'
import { NavLink, Navigate, Route, Routes } from 'react-router-dom'
import TrashPage from './pages/TrashPage'
import WorksheetsPage from './pages/compose/WorksheetsPage'

const BankPage = lazy(() => import('./pages/bank/BankPage'))
const ComposePage = lazy(() => import('./pages/compose/ComposePage'))

// v2 정리 중(설계서 11장 0단계): 사진 등록·작업 현황·나누기·검수 화면은 없앴다. 책 등록·책 상세 화면은 3단계,
// 시험지 만들기·미리보기는 4단계에서 만든다. 휴지통은 v2 데이터 모델에서 "제외"로 바뀐다.
const screens = [
  { path: '/bank', title: '문제은행' },
  { path: '/compose', title: '문제지 만들기' },
  { path: '/worksheets', title: '저장된 문제지' },
  { path: '/trash', title: '휴지통' },
  { path: '/settings', title: '설정' },
]

const built: Record<string, React.ReactNode> = {
  '/bank': <BankPage />,
  '/compose': <ComposePage />,
  '/worksheets': <WorksheetsPage />,
  '/trash': <TrashPage />,
}

export default function App() {
  const [server, setServer] = useState('확인 중')

  useEffect(() => {
    fetch('/api/health')
      .then((res) => res.json())
      .then((body: { status: string; version: string }) => setServer(`실행 중 · v${body.version}`))
      .catch(() => setServer('서버에 연결할 수 없습니다'))
  }, [])

  return (
    <div className="app">
      <nav className="nav">
        <strong>수학 문제지</strong>
        {screens.map((s) => (
          <NavLink key={s.path} to={s.path}>
            {s.title}
          </NavLink>
        ))}
        <span className="server-status">{server}</span>
      </nav>
      <main className="main">
        <Suspense fallback={<p className="help">화면을 불러오는 중…</p>}>
        <Routes>
          <Route path="/" element={<Navigate to="/bank" replace />} />
          {screens.map((s) => (
            <Route key={s.path} path={s.path} element={built[s.path] ?? <h1>{s.title}</h1>} />
          ))}
          <Route path="*" element={<Navigate to="/bank" replace />} />
        </Routes>
        </Suspense>
      </main>
    </div>
  )
}
