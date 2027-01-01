import { useEffect, useState } from 'react'

export type Route =
  | { page: 'portfolio' }
  | { page: 'aircraft'; msn: string }
  | { page: 'sheet'; msn: string; documentId: number }

/** Reads the route from the URL hash, e.g. #/aircraft/DEMO-9001, so links and the back button work. */
export function parseHash(hash: string): Route {
  const sheet = /^#\/aircraft\/([^/]+)\/documents\/(\d+)$/.exec(hash)
  if (sheet) return { page: 'sheet', msn: decodeURIComponent(sheet[1]), documentId: Number(sheet[2]) }
  const match = /^#\/aircraft\/([^/]+)$/.exec(hash)
  return match ? { page: 'aircraft', msn: decodeURIComponent(match[1]) } : { page: 'portfolio' }
}

export function aircraftHref(msn: string): string {
  return `#/aircraft/${encodeURIComponent(msn)}`
}

/** The review page of one uploaded status sheet. */
export function sheetHref(msn: string, documentId: number): string {
  return `${aircraftHref(msn)}/documents/${documentId}`
}

export function useHashRoute(): Route {
  const [route, setRoute] = useState(() => parseHash(window.location.hash))
  useEffect(() => {
    const onChange = () => setRoute(parseHash(window.location.hash))
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])
  return route
}
