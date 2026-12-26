import { useCallback, useEffect, useRef, useState } from 'react'

/** Listens while mounted. The handler may change between renders. */
export function useEvent<T>(subscribe: (f: (value: T) => void) => Promise<() => void>, handler: (value: T) => void) {
  const latest = useRef(handler)
  useEffect(() => {
    latest.current = handler
  })
  useEffect(() => {
    const listening = subscribe((value) => latest.current(value))
    return () => void listening.then((stop) => stop())
  }, [subscribe])
}

/** True once `on` has lasted, so that fast calls show no spinner. */
export function useLasting(on: boolean, ms = 350): boolean {
  const [lasted, setLasted] = useState(false)
  useEffect(() => {
    if (!on) return
    const timer = setTimeout(() => setLasted(true), ms)
    return () => {
      clearTimeout(timer)
      setLasted(false)
    }
  }, [on, ms])
  return on && lasted
}

export type Loaded<T> = { data: T | undefined; error: unknown; reload: () => void }

/** Fetches now and again on reload. Old data stays until the new data is there. */
export function useLoaded<T>(fetch: () => Promise<T>): Loaded<T> {
  const [state, setState] = useState<{ data: T | undefined; error: unknown }>({ data: undefined, error: undefined })
  const run = useRef(0)
  const latest = useRef(fetch)
  useEffect(() => {
    latest.current = fetch
  })
  const reload = useCallback(() => {
    const mine = ++run.current
    latest.current().then(
      (data) => mine === run.current && setState({ data, error: undefined }),
      (error: unknown) => mine === run.current && setState((old) => ({ data: old.data, error })),
    )
  }, [])
  useEffect(() => {
    reload()
    return () => void run.current++
  }, [reload])
  return { ...state, reload }
}
