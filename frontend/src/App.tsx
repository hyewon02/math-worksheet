import { lazy, Suspense, useEffect, useState } from 'react'
import { NavLink, Navigate, Route, Routes } from 'react-router-dom'
import JobsPage from './pages/JobsPage'
import UploadPage from './pages/UploadPage'
import ReviewNext from './pages/review/ReviewNext'
import TrashPage from './pages/TrashPage'
import WorksheetsPage from './pages/compose/WorksheetsPage'

// 검수·나누기 화면은 수식 편집기(MathLive)·본문 편집기(CodeMirror)가 무거워 처음 열 때 불러온다
const ReviewPage = lazy(() => import('./pages/review/ReviewPage'))
const SplitPage = lazy(() => import('./pages/split/SplitPage'))
const BankPage = lazy(() => import('./pages/bank/BankPage'))
const ComposePage = lazy(() => import('./pages/compose/ComposePage'))

// 화면 8개(7장). 사진 등록·작업 현황·검수는 문제은행을 채우고, 나머지는 문제은행만으로 문제지를 만든다.
const screens = [
  { path: '/upload', title: '사진 등록' },
  { path: '/jobs', title: '작업 현황' },
  { path: '/review', title: '검수' },
  { path: '/bank', title: '문제은행' },
  { path: '/compose', title: '문제지 만들기' },
  { path: '/worksheets', title: '저장된 문제지' },
  { path: '/trash', title: '휴지통' },
  { path: '/settings', title: '설정' },
]

const built: Record<string, React.ReactNode> = {
  '/upload': <UploadPage />,
  '/jobs': <JobsPage />,
  '/review': <ReviewNext />,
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
          <Route path="/review/split/:batchId" element={<SplitPage />} />
          <Route path="/review/problem/:id" element={<ReviewPage />} />
          {screens.map((s) => (
            <Route key={s.path} path={s.path} element={built[s.path] ?? <h1>{s.title}</h1>} />
          ))}
        </Routes>
        </Suspense>
      </main>
    </div>
  )
}
