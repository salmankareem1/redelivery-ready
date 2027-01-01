import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { api, type Asset, type SheetDocument, type SheetKind } from './api.ts'
import { sheetKindName } from './labels.ts'
import { sheetHref } from './useHashRoute.ts'

const POLL_MS = 2000

/** Upload an aircraft's LLP status sheets, have them read, and open each one for review. */
export default function StatusSheets({ msn }: { msn: string }) {
  const [assets, setAssets] = useState<Asset[]>([])
  const [documents, setDocuments] = useState<SheetDocument[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(
    () =>
      api
        .listAssets(msn)
        .then(async (list) => {
          const perAsset = await Promise.all(list.map((a) => api.listDocuments(a.id)))
          setAssets(list)
          setDocuments(perAsset.flat())
        })
        .catch((e: Error) => setError(e.message)),
    [msn],
  )

  useEffect(() => {
    void load()
  }, [load])

  const reading = (documents ?? []).some((d) => d.readingStatus === 'READING')
  useEffect(() => {
    if (!reading) return
    const timer = setInterval(() => void load(), POLL_MS)
    return () => clearInterval(timer)
  }, [reading, load])

  async function read(id: number) {
    setError(null)
    try {
      await api.readDocument(id)
    } catch (e) {
      setError((e as Error).message)
    }
    await load()
  }

  return (
    <section className="sheets" aria-labelledby="sheets-heading">
      <h2 id="sheets-heading">Status sheets</h2>

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      {documents !== null && documents.length === 0 && (
        <p className="empty">No sheets uploaded yet. Upload a PDF or scan to have it read.</p>
      )}
      {documents !== null && documents.length > 0 && (
        <table aria-label="Uploaded status sheets">
          <thead>
            <tr>
              <th>Engine</th>
              <th>Sheet</th>
              <th>File</th>
              <th>Status</th>
              <th></th>
            </tr>
          </thead>
          <tbody>
            {documents.map((d) => (
              <tr key={d.id}>
                <td>{d.assetSerialNumber}</td>
                <td>{sheetKindName(d.sheetKind)}</td>
                <td className="file">{d.fileName}</td>
                <td>{status(d)}</td>
                <td className="row-actions">
                  {d.readingStatus === 'READ' && (
                    <a href={sheetHref(msn, d.id)}>{d.sheetReviewStatus === 'AWAITING_REVIEW' ? 'Review' : 'View'}</a>
                  )}
                  {canRead(d) && (
                    <button type="button" className="secondary" onClick={() => void read(d.id)}>
                      {d.readingStatus === 'UPLOADED' ? 'Read with AI' : 'Read again'}
                    </button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      {assets.length > 0 && <UploadForm assets={assets} onUploaded={load} />}
    </section>
  )
}

function canRead(d: SheetDocument): boolean {
  return (
    d.readingStatus === 'UPLOADED' ||
    d.readingStatus === 'FAILED' ||
    (d.readingStatus === 'READ' && d.sheetReviewStatus === 'REJECTED')
  )
}

function status(d: SheetDocument): string {
  switch (d.readingStatus) {
    case 'UPLOADED':
      return 'Not read yet'
    case 'READING':
      return 'Reading…'
    case 'FAILED':
      return `Could not be read: ${d.errorMessage ?? 'no reason given'}`
    case 'READ':
      if (d.sheetReviewStatus === 'ACCEPTED') return 'Accepted'
      if (d.sheetReviewStatus === 'REJECTED') return 'Rejected'
      return 'Waiting for review'
  }
}

function UploadForm({ assets, onUploaded }: { assets: Asset[]; onUploaded: () => Promise<void> }) {
  const [assetId, setAssetId] = useState('')
  const [kind, setKind] = useState<SheetKind | ''>('')
  const [file, setFile] = useState<File | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [uploading, setUploading] = useState(false)

  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = e.currentTarget
    // Nothing is preselected: a sheet filed under the wrong engine or kind would be compared with the wrong one.
    if (!assetId || !kind || !file) {
      setError('Choose the engine, the kind of sheet and a file.')
      return
    }
    setError(null)
    setUploading(true)
    try {
      await api.uploadSheet(Number(assetId), kind, file)
      form.reset()
      setFile(null)
      await onUploaded()
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setUploading(false)
    }
  }

  return (
    <form className="upload" onSubmit={submit} aria-label="Upload a status sheet">
      <label>
        Engine
        <select value={assetId} onChange={(e) => setAssetId(e.target.value)}>
          <option value="">Choose…</option>
          {assets.map((a) => (
            <option key={a.id} value={a.id}>
              {a.position ? `${a.position} ` : ''}
              {a.serialNumber}
            </option>
          ))}
        </select>
      </label>
      <label>
        Kind of sheet
        <select value={kind} onChange={(e) => setKind(e.target.value as SheetKind | '')}>
          <option value="">Choose…</option>
          <option value="CURRENT">{sheetKindName('CURRENT')}</option>
          <option value="LAST_ACCEPTED">{sheetKindName('LAST_ACCEPTED')}</option>
        </select>
      </label>
      <label>
        File (PDF, JPEG or PNG)
        <input
          type="file"
          accept="application/pdf,image/jpeg,image/png"
          onChange={(e) => setFile(e.target.files?.[0] ?? null)}
        />
      </label>
      <button type="submit" disabled={uploading}>
        {uploading ? 'Uploading…' : 'Upload'}
      </button>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <p className="hint">Synthetic documents only. Reading a sheet sends the file to Anthropic’s API, if reading is turned on.</p>
    </form>
  )
}
