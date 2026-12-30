import { useEffect, useState } from 'react'

export type Route = { page: 'portfolio' } | { page: 'aircraft'; msn: string }

/** Reads the route from the URL hash, e.g. #/aircraft/DEMO-9001, so links and the back button work. */
export function parseHash(hash: string): Route {
  const match = /^#\/aircraft\/([^/]+)$/.exec(hash)
  return match ? { page: 'aircraft', msn: decodeURIComponent(match[1]) } : { page: 'portfolio' }
}

export function aircraftHref(msn: string): string {
  return `#/aircraft/${encodeURIComponent(msn)}`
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
