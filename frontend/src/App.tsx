import { lazy, Suspense, useEffect, useState } from 'react'
import { NavLink, Navigate, Route, Routes } from 'react-router-dom'
import WorksheetsPage from './pages/compose/WorksheetsPage'

const BankPage = lazy(() => import('./pages/bank/BankPage'))
const ComposePage = lazy(() => import('./pages/compose/ComposePage'))
const BooksPage = lazy(() => import('./pages/books/BooksPage'))
const BookPage = lazy(() => import('./pages/books/BookPage'))
const SettingsPage = lazy(() => import('./pages/settings/SettingsPage'))
const CostsPage = lazy(() => import('./pages/usage/CostsPage'))

// v2(설계서 7장): 책 등록·책 상세는 3단계, 시험지 만들기·미리보기는 4단계에서 만든다. 휴지통은 없고 문제은행의 "제외"·"다시 쓰기"로 바뀌었다.
const screens = [
  { path: '/books', title: '책' },
  { path: '/bank', title: '문제은행' },
  { path: '/compose', title: '문제지 만들기' },
  { path: '/worksheets', title: '저장된 문제지' },
  { path: '/costs', title: '사용 요금' },
  { path: '/settings', title: '설정' },
]

const built: Record<string, React.ReactNode> = {
  '/books': <BooksPage />,
  '/settings': <SettingsPage />,
  '/costs': <CostsPage />,
  '/bank': <BankPage />,
  '/compose': <ComposePage />,
  '/worksheets': <WorksheetsPage />,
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
          <Route path="/books/:id" element={<BookPage />} />
          <Route path="*" element={<Navigate to="/bank" replace />} />
        </Routes>
        </Suspense>
      </main>
    </div>
  )
}
