/**
 * Photo proof on a delivery, bill, stage or payment request: thumbnails, a full view, and buttons to
 * take a photo or pick a file. Upload and download helpers are in files.ts.
 */
import { useEffect, useRef, useState, type ChangeEvent } from 'react'
import { api, type Attachment } from './api'
import { ACCEPT, isImage, shrink, useFileUrl } from './files'
import { day } from './format'
import { useAction } from './hooks'
import { ErrorText } from './ui'

/**
 * Files on one item. `open` says whether files can still be added (the screen works it out from
 * rules.ts); people remove only their own files, and only while open. The backend checks both.
 */
export function Attachments({ projectId, me, title, files, open, add, after, hint }: {
  projectId: number
  me: number
  title: string
  files: Attachment[]
  open: boolean
  add: (file: Blob, name: string) => Promise<unknown>
  after: () => void
  hint?: string
}) {
  const action = useAction()
  const [viewing, setViewing] = useState<Attachment>()
  if (!open && files.length === 0) return null

  const pick = (e: ChangeEvent<HTMLInputElement>) => {
    const chosen = [...(e.target.files ?? [])]
    e.target.value = '' // the same photo can be picked again after an error
    if (chosen.length === 0) return
    void action.run(async () => {
      for (const file of chosen) {
        const { blob, name } = await shrink(file)
        await add(blob, name)
      }
    }, after)
  }

  return (
    <div className="files">
      <p className="files-title">{title}{files.length > 0 && <span className="muted num"> ({files.length})</span>}</p>
      {files.length === 0 && hint && <p className="small muted">{hint}</p>}
      {files.length > 0 && (
        <ul className="thumbs">
          {files.map((a) => <li key={a.id}><Thumb projectId={projectId} a={a} onOpen={() => setViewing(a)} /></li>)}
        </ul>
      )}
      {open && (
        <div className="btns">
          <label className={`btn quiet file-btn${action.busy ? ' busy' : ''}`}>
            Take photo
            <input type="file" accept="image/*" capture="environment" disabled={action.busy} onChange={pick} />
          </label>
          <label className={`btn quiet file-btn${action.busy ? ' busy' : ''}`}>
            Add photo or PDF
            <input type="file" accept={ACCEPT} multiple disabled={action.busy} onChange={pick} />
          </label>
        </div>
      )}
      {action.busy && <p className="small muted" aria-live="polite">Uploading…</p>}
      <ErrorText error={action.error} />
      {viewing && (
        <Viewer projectId={projectId} a={viewing} canRemove={open && viewing.uploadedBy === me}
          onClose={() => setViewing(undefined)} onRemoved={() => { setViewing(undefined); after() }} />
      )}
    </div>
  )
}

function Thumb({ projectId, a, onOpen }: { projectId: number; a: Attachment; onOpen: () => void }) {
  const { url, failed } = useFileUrl(projectId, a.id, isImage(a))
  return (
    <button type="button" className="thumb" onClick={onOpen} title={`${a.fileName}, ${day(a.uploadedAt)}`}>
      {isImage(a)
        ? url ? <img src={url} alt={a.fileName} /> : <span className="small muted">{failed ? 'Can’t load' : '…'}</span>
        : <span className="pdf"><strong>PDF</strong><span className="small">{a.fileName}</span></span>}
    </button>
  )
}

/** Full view in a modal dialog: the photo, or a link to open the PDF; remove for the uploader. */
function Viewer({ projectId, a, canRemove, onClose, onRemoved }: {
  projectId: number; a: Attachment; canRemove: boolean; onClose: () => void; onRemoved: () => void
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const { url, failed } = useFileUrl(projectId, a.id)
  const action = useAction()

  useEffect(() => {
    const dialog = ref.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  return (
    <dialog ref={ref} className="viewer" onClose={(e) => { if (e.target === ref.current) onClose() }} aria-label={a.fileName}>
      <div className="row">
        <p className="small"><strong>{a.fileName}</strong> <span className="muted">{day(a.uploadedAt)}</span></p>
        <button type="button" className="link-button" onClick={() => ref.current?.close()}>Close</button>
      </div>
      {failed && <p className="error">Can’t load this file. Try again.</p>}
      {url && (isImage(a)
        ? <img src={url} alt={a.fileName} />
        : <p><a className="btn" href={url} target="_blank" rel="noopener">Open PDF</a></p>)}
      {canRemove && (
        <button type="button" className="btn secondary" disabled={action.busy}
          onClick={() => void action.run(() => api.removeFile(projectId, a.id), onRemoved)}>Remove this file</button>
      )}
      <ErrorText error={action.error} />
    </dialog>
  )
}
