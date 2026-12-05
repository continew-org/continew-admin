import { vi } from 'vitest'

export function browserStorage(languages: string[] = ['zh-CN']) {
  function storage() {
    const data = new Map<string, string>()
    return {
      get length() {
        return data.size
      },
      key: (index: number) => [...data.keys()][index] ?? null,
      getItem: (key: string) => data.get(key) ?? null,
      setItem: (key: string, value: string) => void data.set(key, value),
      removeItem: (key: string) => void data.delete(key)
    }
  }
  const localStorage = storage()
  vi.stubGlobal('window', { localStorage, sessionStorage: storage() })
  vi.stubGlobal('navigator', { languages, language: languages[0] })
  vi.stubGlobal('document', { documentElement: { lang: '' } })
  return localStorage
}

/** Separate the response from the request so the test, not the event loop, orders the race. */
export function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason: unknown) => void
  const promise = new Promise<T>((ok, fail) => {
    resolve = ok
    reject = fail
  })
  return { promise, resolve, reject }
}
