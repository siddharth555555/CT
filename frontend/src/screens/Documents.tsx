/**
 * The site's document vault: drawings, approvals, agreements, reports, bills and warranties in one
 * searchable list. Owner, contractor, architect and engineer add papers; everyone on site reads them.
 * "Only me" papers (say, the contractor's own dealer bills) are shown to their uploader alone.
 * A new version of a drawing replaces the old one in the list; older versions stay one tap away.
 */
import { useEffect, useRef, useState, type FormEvent } from 'react'
import { api, type Document, type DocumentFields, type DocumentVisibility, type Role } from '../api'
import { usePaged, useAction, useLoad } from '../hooks'
import { FilterBar, MoreButton } from '../filters'
import { filterKey, listQuery, type FilterSpec } from '../listing'
import { categoryName, day, documentCategories, fileSize } from '../format'
import { canUploadDocuments } from '../rules'
import { ACCEPT, isImage, shrink, useFileUrl } from '../files'
import { ErrorText, Page, ProjectTabs } from '../ui'
import { Select } from '../shell'

const spec: FilterSpec = {
  search: 'Search title, file name or notes',
  statuses: documentCategories.map(([value, label]) => ({ value, label })),
  statusKey: 'category',
  toggles: [{ key: 'allVersions', label: 'Older versions too' }],
  dates: 'Uploaded', sort: true,
}

export default function Documents({ projectId, role, me, query }: { projectId: number; role: Role; me: number; query: URLSearchParams }) {
  const list = usePaged((page) => api.documents(projectId, { ...listQuery(spec, query), page }),
    `docs-${projectId}-${filterKey(spec, query)}`)
  const [open, setOpen] = useState<Document>()
  const canUpload = canUploadDocuments(role)

  return (
    <Page back={{ href: `#/p/${projectId}`, label: 'Overview' }} title="Documents"
      sub="Drawings, approvals, agreements, reports, bills and warranties for this site."
      tabs={<ProjectTabs projectId={projectId} role={role} current="docs" />}>
      {canUpload && (
        <details className="panel">
          <summary>Add a document</summary>
          <DocumentForm projectId={projectId} onSaved={list.reload} />
        </details>
      )}

      <section aria-label="Documents" style={{ marginTop: 16 }}>
        <FilterBar spec={spec} query={query} noun="documents" total={list.total} loading={list.loading} />
        <ErrorText error={list.error} />
        {list.items.length === 0 ? (list.loading ? null : <p className="muted" style={{ marginTop: 12 }}>No documents match.</p>) : (
          <ul className="list" style={{ marginTop: 12 }}>
            {list.items.map((d) => (
              <li key={d.id}>
                <button type="button" className="item" onClick={() => setOpen(d)} style={{ justifyContent: 'space-between' }}>
                  <span>
                    <strong>{d.title}</strong>
                    <span className="small muted">
                      {categoryName(d.category)}{d.revision > 1 && `, version ${d.revision}`}{!d.latest && ' (replaced)'}
                      {d.visibility === 'ONLY_ME' && ', only you see this'}
                    </span>
                    {d.notes && <span className="small" style={{ display: 'block', overflowWrap: 'anywhere' }}>{d.notes}</span>}
                  </span>
                  <span className="small muted num" style={{ textAlign: 'right' }}>{day(d.uploadedAt)}<br />{d.uploadedByName}</span>
                </button>
              </li>
            ))}
          </ul>
        )}
        <MoreButton shown={list.items.length} total={list.total} loading={list.loading} onMore={list.loadMore} />
      </section>

      {open && (
        <DocumentDialog projectId={projectId} me={me} doc={open} canUpload={canUpload}
          onClose={() => setOpen(undefined)} onChanged={() => { setOpen(undefined); list.reload() }} />
      )}
    </Page>
  )
}

/**
 * Upload form, or (with `replaces`) the form for a new version, which starts from the old version's
 * details. Photos shrink before upload like other attachments; PDFs go as they are.
 */
function DocumentForm({ projectId, replaces, onSaved }: { projectId: number; replaces?: Document; onSaved: () => void }) {
  const [file, setFile] = useState<File>()
  const [fields, setFields] = useState<DocumentFields>({
    title: replaces?.title ?? '', category: replaces?.category ?? 'DRAWING',
    notes: '', visibility: replaces?.visibility ?? 'EVERYONE',
  })
  const action = useAction()
  const set = (patch: Partial<DocumentFields>) => setFields({ ...fields, ...patch })

  const submit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault()
    if (!file) return
    const form = e.currentTarget
    void action.run(async () => {
      const { blob, name } = await shrink(file)
      await api.addDocument(projectId, { ...fields, replaces: replaces?.id }, blob, name)
    }, () => {
      form.reset()
      setFile(undefined)
      setFields({ ...fields, title: replaces ? fields.title : '', notes: '' })
      onSaved()
    })
  }

  return (
    <form className="form" onSubmit={submit}>
      <label>File<span className="hint">PDF or photo</span>
        <input type="file" accept={ACCEPT} required onChange={(e) => {
          const chosen = e.target.files?.[0]
          setFile(chosen)
          if (chosen && !fields.title.trim()) set({ title: chosen.name.replace(/\.[^.]+$/, '').slice(0, 200) })
        }} />
      </label>
      <DetailFields fields={fields} set={set} notesHint={replaces ? 'What changed in this version' : 'Optional'} />
      <button className="btn" type="submit" disabled={action.busy || !file}>
        {action.busy ? 'Uploading…' : replaces ? 'Upload new version' : 'Add document'}
      </button>
      <ErrorText error={action.error} />
    </form>
  )
}

function DetailFields({ fields, set, notesHint }: {
  fields: DocumentFields; set: (patch: Partial<DocumentFields>) => void; notesHint: string
}) {
  return (
    <>
      <label>Title<input required maxLength={200} value={fields.title} onChange={(e) => set({ title: e.target.value })} /></label>
      <label>Category
        <Select value={fields.category} onChange={(v) => set({ category: v })}>
          {documentCategories.map(([code, name]) => <option key={code} value={code}>{name}</option>)}
        </Select>
      </label>
      <label>Notes<span className="hint">{notesHint}</span>
        <textarea maxLength={500} rows={2} value={fields.notes ?? ''} onChange={(e) => set({ notes: e.target.value })} />
      </label>
      <label>Who sees it
        <Select value={fields.visibility} onChange={(v) => set({ visibility: v as DocumentVisibility })}>
          <option value="EVERYONE">Everyone on this site</option>
          <option value="ONLY_ME">Only me</option>
        </Select>
      </label>
    </>
  )
}

/** One document in a modal: the file, its versions, and what the caller may do with it. */
function DocumentDialog({ projectId, me, doc, canUpload, onClose, onChanged }: {
  projectId: number; me: number; doc: Document; canUpload: boolean; onClose: () => void; onChanged: () => void
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const { url, failed } = useFileUrl(projectId, doc.id)
  const versions = useLoad(() => api.documentVersions(projectId, doc.id), `doc-versions-${doc.id}`)
  const [mode, setMode] = useState<'view' | 'edit' | 'version'>('view')
  const [fields, setFields] = useState<DocumentFields>({ title: doc.title, category: doc.category, notes: doc.notes ?? '', visibility: doc.visibility })
  const action = useAction()
  const mine = doc.uploadedBy === me

  useEffect(() => {
    const dialog = ref.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  const save = (e: FormEvent) => {
    e.preventDefault()
    void action.run(() => api.updateDocument(projectId, doc.id, fields), onChanged)
  }

  return (
    <dialog ref={ref} className="viewer" onClose={(e) => { if (e.target === ref.current) onClose() }} aria-label={doc.title}>
      <div className="row">
        <p><strong>{doc.title}</strong><span className="small muted" style={{ display: 'block' }}>
          {categoryName(doc.category)}, version {doc.revision}, {doc.fileName} ({fileSize(doc.sizeBytes)})
          <br />Added by {doc.uploadedByName} on {day(doc.uploadedAt)}</span></p>
        <button type="button" className="link-button" onClick={() => ref.current?.close()}>Close</button>
      </div>
      {failed && <p className="error">Can’t load this file. Try again.</p>}
      {url && (isImage(doc)
        ? <img src={url} alt={doc.title} />
        : <p><a className="btn" href={url} target="_blank" rel="noopener">Open PDF</a></p>)}

      {(versions.data?.length ?? 0) > 1 && (
        <div>
          <p className="files-title">Versions</p>
          <ul className="list">
            {versions.data?.map((v) => (
              <li key={v.id} className="item">
                <VersionLink projectId={projectId} v={v} current={v.id === doc.id} />
              </li>
            ))}
          </ul>
        </div>
      )}

      {mode === 'view' && (
        <div className="btns">
          {canUpload && doc.latest && <button type="button" className="btn quiet" onClick={() => setMode('version')}>Upload new version</button>}
          {mine && <button type="button" className="btn quiet" onClick={() => setMode('edit')}>Edit details</button>}
          {mine && (
            <button type="button" className="btn secondary" disabled={action.busy}
              onClick={() => void action.run(() => api.removeFile(projectId, doc.id), onChanged)}>Remove</button>
          )}
        </div>
      )}
      {mode === 'edit' && (
        <form className="form" onSubmit={save}>
          <DetailFields fields={fields} set={(patch) => setFields({ ...fields, ...patch })} notesHint="Optional" />
          <div className="btns">
            <button className="btn" type="submit" disabled={action.busy}>{action.busy ? 'Saving…' : 'Save'}</button>
            <button type="button" className="btn quiet" onClick={() => setMode('view')}>Cancel</button>
          </div>
        </form>
      )}
      {mode === 'version' && <DocumentForm projectId={projectId} replaces={doc} onSaved={onChanged} />}
      <ErrorText error={action.error} />
    </dialog>
  )
}

/** A version row: "Get file" fetches that version, then it opens in a new tab. */
function VersionLink({ projectId, v, current }: { projectId: number; v: Document; current: boolean }) {
  const [load, setLoad] = useState(false)
  const { url, failed } = useFileUrl(projectId, v.id, load)
  return (
    <span className="small">
      <strong>Version {v.revision}{current && ' (this one)'}</strong>{day(v.uploadedAt)}, {v.uploadedByName}
      {v.notes && <span className="muted" style={{ display: 'block' }}>{v.notes}</span>}
      {!current && (url
        ? <a href={url} target="_blank" rel="noopener">Open file</a>
        : <button type="button" className="link-button" disabled={load} onClick={() => setLoad(true)}>
          {failed ? 'Can’t load this file' : load ? 'Loading…' : 'Get file'}</button>)}
    </span>
  )
}
