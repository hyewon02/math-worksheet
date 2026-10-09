import { useCallback, useEffect, useState } from 'react'
import { type ComposeDraft, loadDraft, saveDraft } from './draft'

/** 문제지 만들기 초안. 문제은행·문제지 만들기·저장된 문제지 화면이 같이 쓰고, 다른 탭에서 바꿔도 따라간다 */
export function useDraft(): [ComposeDraft, (next: ComposeDraft) => void] {
  const [draft, setDraft] = useState<ComposeDraft>(loadDraft)

  useEffect(() => {
    const onStorage = () => setDraft(loadDraft())
    window.addEventListener('storage', onStorage)
    return () => window.removeEventListener('storage', onStorage)
  }, [])

  const update = useCallback((next: ComposeDraft) => {
    setDraft(next)
    saveDraft(next)
  }, [])

  return [draft, update]
}
