// Types and calls for the backend API. All data is synthetic.

export type Aircraft = {
  id: number
  msn: string
  model: string
  manufacturer: string
  lessee: string
  scheduledRedeliveryDate: string
}

export type Severity = 'INFO' | 'WARNING' | 'CRITICAL'
export type FindingStatus = 'OPEN' | 'CONFIRMED' | 'DISMISSED'

export type LineView = {
  id: number
  partNumber: string | null
  serialNumber: string | null
  module: string | null
  sheetDate: string
}

export type Finding = {
  id: number
  ruleCode: string
  severity: Severity
  status: FindingStatus
  message: string
  aircraftMsn: string
  assetSerialNumber: string | null
  assetPosition: string | null
  current: LineView | null
  accepted: LineView | null
  evidence: Record<string, unknown>
  createdAt: string
  reviewedBy: string | null
  reviewerRole: string | null
  reviewedAt: string | null
  reviewNote: string | null
}

export type AssetRun = {
  assetSerialNumber: string
  position: string | null
  created: number
  alreadyKnown: number
  note: string | null
}

export type RulesRun = {
  msn: string
  created: number
  alreadyKnown: number
  assets: AssetRun[]
}

export type Review = {
  reviewedBy: string
  reviewerRole: string
  note: string
}

/** An error from the API, carrying its readable "detail" when there is one. */
export class ApiError extends Error {
  readonly status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  let res: Response
  try {
    res = await fetch(url, init)
  } catch {
    throw new ApiError(0, 'Could not reach the backend. Is it running?')
  }
  if (!res.ok) {
    let detail = `HTTP ${res.status}`
    try {
      const body = (await res.json()) as { detail?: string }
      if (body.detail) detail = body.detail
    } catch {
      // not JSON: keep the status
    }
    throw new ApiError(res.status, detail)
  }
  return (await res.json()) as T
}

function post<T>(url: string, body?: unknown): Promise<T> {
  return request<T>(url, {
    method: 'POST',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
}

const enc = encodeURIComponent

export const api = {
  listAircraft: () => request<Aircraft[]>('/api/aircraft'),
  listFindings: (msn: string) => request<Finding[]>(`/api/aircraft/${enc(msn)}/findings`),
  runRules: (msn: string) => post<RulesRun>(`/api/aircraft/${enc(msn)}/rules/run`),
  confirm: (id: number, review: Review) => post<Finding>(`/api/findings/${id}/confirm`, review),
  dismiss: (id: number, review: Review) => post<Finding>(`/api/findings/${id}/dismiss`, review),
}
