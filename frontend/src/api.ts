// Types and calls for the backend API. All data is synthetic.

export type Aircraft = {
  id: number
  msn: string
  model: string
  manufacturer: string
  lessee: string
  scheduledRedeliveryDate: string
}

export type RiskLevel = 'HIGH' | 'MEDIUM' | 'LOW' | 'NONE'

/** One aircraft's priority: how it was scored, and what could not be assessed. */
export type AircraftRisk = {
  msn: string
  model: string
  lessee: string
  scheduledRedeliveryDate: string
  daysToReturn: number
  score: number
  level: RiskLevel
  reasons: string[]
  gaps: string[]
  outdatedFindings: number
}

/** One thing waiting for a person's decision: a sheet to review or a finding to confirm or dismiss. */
export type ReviewItem = {
  id: number
  msn: string
  assetSerialNumber: string | null
  daysToReturn: number
  urgency: number
} & (
  | { kind: 'SHEET'; sheetKind: SheetKind; sheetDate: string; documentId: number }
  | { kind: 'FINDING'; severity: Severity; ruleCode: string; partNumber: string | null }
)

/** The user's own figures; null while a field is empty. */
export type DelayCostRequest = {
  dailyRent: number | null
  otherDailyCosts: number | null
  lowDays: number | null
  expectedDays: number | null
  highDays: number | null
}

export type DelayCase = { days: number; cost: number }
export type DelayCost = { costPerDay: number; low: DelayCase; expected: DelayCase; high: DelayCase }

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

export type Asset = {
  id: number
  assetType: string
  serialNumber: string
  model: string | null
  position: string | null
}

export type SheetKind = 'CURRENT' | 'LAST_ACCEPTED'
export type SheetReviewStatus = 'AWAITING_REVIEW' | 'ACCEPTED' | 'REJECTED'

export type SheetDocument = {
  id: number
  assetId: number
  assetSerialNumber: string
  sheetKind: SheetKind
  fileName: string
  contentType: string
  readingStatus: 'UPLOADED' | 'READING' | 'READ' | 'FAILED'
  errorMessage: string | null
  uploadedAt: string
  sheetReviewStatus: SheetReviewStatus | null
}

export type SheetLimit = {
  unit: string
  limit: number
  used: number | null
  remaining: number | null
  startDate: string | null
}

export type SheetLine = {
  id: number
  partNumber: string | null
  serialNumber: string | null
  description: string | null
  module: string | null
  page: number | null
  row: number | null
  confidence: number | null
  validationStatus: string
  note: string | null
  limits: SheetLimit[]
}

export type Sheet = {
  id: number
  documentId: number
  assetSerialNumber: string
  sheetKind: SheetKind
  asOfDate: string
  assetTsn: number | null
  assetCsn: number | null
  thrustRating: string | null
  reviewStatus: SheetReviewStatus
  reviewedBy: string | null
  reviewedAt: string | null
  reviewNote: string | null
  lines: SheetLine[]
}

export type SheetReview = { reviewedBy: string; note: string; checkedLineIds?: number[] }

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

/** The original uploaded file, for showing next to what was read from it. */
export const documentFileUrl = (id: number) => `/api/documents/${id}/file`

export const api = {
  listAircraft: () => request<Aircraft[]>('/api/aircraft'),
  portfolioRisk: () => request<AircraftRisk[]>('/api/portfolio/risk'),
  portfolioReviews: () => request<ReviewItem[]>('/api/portfolio/reviews'),
  delayCost: (figures: DelayCostRequest) => post<DelayCost>('/api/delay-cost', figures),
  listFindings: (msn: string) => request<Finding[]>(`/api/aircraft/${enc(msn)}/findings`),
  runRules: (msn: string) => post<RulesRun>(`/api/aircraft/${enc(msn)}/rules/run`),
  confirm: (id: number, review: Review) => post<Finding>(`/api/findings/${id}/confirm`, review),
  dismiss: (id: number, review: Review) => post<Finding>(`/api/findings/${id}/dismiss`, review),
  listAssets: (msn: string) => request<Asset[]>(`/api/aircraft/${enc(msn)}/assets`),
  listDocuments: (assetId: number) => request<SheetDocument[]>(`/api/assets/${assetId}/documents`),
  uploadSheet: (assetId: number, kind: SheetKind, file: File) => {
    const body = new FormData()
    body.append('sheetKind', kind)
    body.append('file', file)
    return request<SheetDocument>(`/api/assets/${assetId}/documents`, { method: 'POST', body })
  },
  readDocument: (id: number) => post<SheetDocument>(`/api/documents/${id}/read`),
  getDocument: (id: number) => request<SheetDocument>(`/api/documents/${id}`),
  getSheet: (documentId: number) => request<Sheet>(`/api/documents/${documentId}/sheet`),
  acceptSheet: (id: number, review: SheetReview) => post<Sheet>(`/api/sheets/${id}/accept`, review),
  rejectSheet: (id: number, review: SheetReview) => post<Sheet>(`/api/sheets/${id}/reject`, review),
}
