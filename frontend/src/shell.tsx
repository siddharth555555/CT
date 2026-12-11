/**
 * The app's frame, as in the design prototype: the logo, line icons, the styled dropdown, the bottom sheet,
 * The signed-in person and their sites reach every screen through ShellContext (hooks.ts).
 * Laptop: a navy sidebar with the site dropdown and the site's pages. Phone: a top bar with the logo and the
 * site dropdown, and five bottom tabs (see ProjectTabs in ui.tsx).
 */
import { useEffect, useRef, type ReactNode, type SelectHTMLAttributes } from 'react'
import type { ProjectSummary } from './api'
import { go } from './hooks'

/** The "Frame" logo: three floor slabs on two columns, navy on amber. No letters, so it stays sharp small. */
export function Logo({ size = 40, label }: { size?: number; label?: string }) {
  return (
    <svg width={size} height={size} viewBox="0 0 40 40" role={label ? 'img' : undefined} aria-label={label} aria-hidden={label ? undefined : true}>
      <rect width="40" height="40" rx="10" fill="#FCA311" />
      <path d="M9.5 12.5h21M9.5 20.5h21M9.5 28.5h21" stroke="#14213D" strokeWidth="3.2" strokeLinecap="round" />
      <path d="M13 12.5v16M27 12.5v16" stroke="#14213D" strokeWidth="2.6" strokeLinecap="round" />
    </svg>
  )
}

const paths: Record<string, ReactNode> = {
  overview: <><path d="M4 11.5 12 5l8 6.5" /><path d="M6 10v9.5h12V10" /><path d="M10 19.5v-5h4v5" /></>,
  log: <><rect x="5" y="4" width="14" height="17" rx="2" /><path d="M9 4v2.5h6V4M9 11h6M9 15h4" /></>,
  stages: <><path d="m12 4 8 4-8 4-8-4 8-4Z" /><path d="m4 12 8 4 8-4M4 16l8 4 8-4" /></>,
  orders: <><path d="M3 6.5h11v10H3zM14 9.5h4l3 3.5v3.5h-7" /><circle cx="7" cy="17.5" r="1.8" /><circle cx="17" cy="17.5" r="1.8" /></>,
  money: <><path d="M7 5h10M7 9.5h10M7 5c5 0 6.5 2 6.5 4.5S11.5 14 7 14l7.5 6" /></>,
  sites: <><rect x="4" y="4" width="7" height="7" rx="1.5" /><rect x="13" y="4" width="7" height="7" rx="1.5" /><rect x="4" y="13" width="7" height="7" rx="1.5" /><rect x="13" y="13" width="7" height="7" rx="1.5" /></>,
  docs: <><path d="M7 3.5h7l4 4V20.5H7z" /><path d="M14 3.5V8h4M10 12.5h5M10 16h5" /></>,
  history: <><circle cx="12" cy="12" r="8.5" /><path d="M12 7.5V12l3 2" /></>,
  supply: <><path d="M4 8.5 12 4l8 4.5v7L12 20l-8-4.5z" /><path d="m4 8.5 8 4.5 8-4.5M12 13v7" /></>,
  plus: <path d="M12 5v14M5 12h14" />,
  minus: <path d="M5 12h14" />,
  close: <path d="M6 6l12 12M18 6 6 18" />,
  chevron: <path d="m6 9 6 6 6-6" />,
}
export type IconName = keyof typeof paths

/** A line icon, decorative: the button or link next to it carries the words. */
export function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name]}</svg>
  )
}

/** The native select, drawn 48 px tall with one chevron. */
export function Select({ children, ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <span className="select">
      <select {...props}>{children}</select>
      <Icon name="chevron" size={18} />
    </span>
  )
}

/** Which site you are on; choosing another opens its overview. */
export function SiteSelect({ sites, current, label }: { sites: ProjectSummary[]; current?: number; label?: string }) {
  return (
    <Select aria-label={label ?? 'Site'} value={current ?? ''} onChange={(e) => go(e.target.value ? `/p/${e.target.value}` : '/')}>
      {current === undefined && <option value="">Choose a site</option>}
      {sites.map((p) => <option key={p.id} value={p.id}>{p.name}</option>)}
    </Select>
  )
}

/** A bottom sheet on a phone and a centred dialog on a laptop, on the browser's own <dialog> (focus and Esc built in). */
export function Sheet({ open, title, tag, onClose, children }: {
  open: boolean; title: string; tag?: string; onClose: () => void; children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) d.showModal()
    if (!open && d.open) d.close()
  }, [open])
  return (
    <dialog ref={ref} className="sheet" aria-labelledby="sheet-title" onClose={onClose}
      onClick={(e) => { if (e.target === ref.current) onClose() }}>
      {open && (
        <>
          <div className="sheet-head">
            <div>{tag && <span className="small muted">{tag}</span>}<h2 id="sheet-title">{title}</h2></div>
            <button type="button" className="close" aria-label="Close" onClick={onClose}><Icon name="close" /></button>
          </div>
          {children}
        </>
      )}
    </dialog>
  )
}
