import { vi } from 'vitest'
import type { Aircraft, Finding } from '../api.ts'

// A fake backend for tests: answers fetch() by URL, records every call. Fictional data only.

export const AIRCRAFT: Aircraft[] = [
  {
    id: 1,
    msn: 'DEMO-9001',
    model: 'A320-200',
    manufacturer: 'Airbus',
    lessee: 'Atlantic Example Air',
    scheduledRedeliveryDate: '2027-06-30',
  },
]

export function finding(overrides: Partial<Finding> = {}): Finding {
  return {
    id: 1,
    ruleCode: 'LLP_SERIAL_CHANGED',
    severity: 'WARNING',
    status: 'OPEN',
    message: 'Part DEMO-HPT-D1 has serial SN-DEMO-777-3 on the current sheet but SN-DEMO-001-3 on the last accepted sheet.',
    aircraftMsn: 'DEMO-9001',
    assetSerialNumber: 'ESN-DEMO-001',
    assetPosition: 'ENG1',
    current: { id: 11, partNumber: 'DEMO-HPT-D1', serialNumber: 'SN-DEMO-777-3', module: 'HPT', sheetDate: '2026-11-30' },
    accepted: { id: 3, partNumber: 'DEMO-HPT-D1', serialNumber: 'SN-DEMO-001-3', module: 'HPT', sheetDate: '2025-06-30' },
    evidence: { currentSerialNumber: 'SN-DEMO-777-3', acceptedSerialNumber: 'SN-DEMO-001-3' },
    createdAt: '2026-12-30T10:00:00Z',
    reviewedBy: null,
    reviewerRole: null,
    reviewedAt: null,
    reviewNote: null,
    ...overrides,
  }
}

type Handler = (body: unknown) => { status: number; body: unknown }

export function fakeApi(routes: Record<string, Handler>) {
  const calls: { method: string; url: string; body: unknown }[] = []
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    const body = init?.body ? JSON.parse(init.body as string) : undefined
    calls.push({ method, url, body })
    const handler = routes[`${method} ${url}`]
    const res = handler ? handler(body) : { status: 404, body: { detail: `No fake route for ${method} ${url}` } }
    return new Response(JSON.stringify(res.body), {
      status: res.status,
      headers: { 'Content-Type': 'application/json' },
    })
  })
  vi.stubGlobal('fetch', fetchMock)
  return { calls, posts: () => calls.filter((c) => c.method === 'POST') }
}

export const ok = (body: unknown) => () => ({ status: 200, body })
