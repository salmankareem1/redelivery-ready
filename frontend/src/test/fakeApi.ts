import { vi } from 'vitest'
import type { Aircraft, Finding, Sheet, SheetDocument, SheetLine } from '../api.ts'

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

export function sheetDocument(overrides: Partial<SheetDocument> = {}): SheetDocument {
  return {
    id: 7,
    assetId: 1,
    assetSerialNumber: 'ESN-DEMO-001',
    sheetKind: 'CURRENT',
    fileName: 'demo.pdf',
    contentType: 'application/pdf',
    readingStatus: 'READ',
    errorMessage: null,
    uploadedAt: '2026-12-30T10:00:00Z',
    sheetReviewStatus: 'AWAITING_REVIEW',
    ...overrides,
  }
}

export function sheetLine(row: number, overrides: Partial<SheetLine> = {}): SheetLine {
  return {
    id: 100 + row,
    partNumber: `DEMO-PART-${row}`,
    serialNumber: `SN-DEMO-001-${row}`,
    description: 'Fan disk',
    module: 'FAN/LPC',
    page: 1,
    row,
    confidence: 0.98,
    validationStatus: 'VALID',
    note: null,
    limits: [{ unit: 'CYCLES', limit: 30000, used: 15650, remaining: 14350, startDate: null }],
    ...overrides,
  }
}

export function sheet(overrides: Partial<Sheet> = {}): Sheet {
  return {
    id: 20,
    documentId: 7,
    assetSerialNumber: 'ESN-DEMO-001',
    sheetKind: 'CURRENT',
    asOfDate: '2026-11-30',
    assetTsn: 29890.25,
    assetCsn: 15650,
    thrustRating: 'DEMO-27K',
    reviewStatus: 'AWAITING_REVIEW',
    reviewedBy: null,
    reviewedAt: null,
    reviewNote: null,
    lines: [sheetLine(1), sheetLine(2)],
    ...overrides,
  }
}

type Handler = (body: unknown) => { status: number; body: unknown }

export function fakeApi(routes: Record<string, Handler>) {
  const calls: { method: string; url: string; body: unknown }[] = []
  const fetchMock = vi.fn(async (url: string, init?: RequestInit) => {
    const method = init?.method ?? 'GET'
    const body =
      init?.body instanceof FormData
        ? Object.fromEntries(init.body)
        : init?.body
          ? JSON.parse(init.body as string)
          : undefined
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
