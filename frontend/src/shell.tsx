/**
 * The app's frame, as in the design prototype: the logo, line icons, the themed dropdown, the bottom sheet.
 * The signed-in person and their sites reach every screen through ShellContext (hooks.ts).
 * Laptop: a navy sidebar with the site dropdown and the site's pages. Phone: a top bar with the logo and the
 * site dropdown, and five bottom tabs (see ProjectTabs in ui.tsx).
 */
import { Children, Fragment, isValidElement, useEffect, useId, useRef, useState, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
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
  bell: <><path d="M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 1.5h-15z" /><path d="M10 20.5a2 2 0 0 0 4 0" /></>,
  search: <><circle cx="11" cy="11" r="6" /><path d="m20 20-4.5-4.5" /></>,
  star: <path d="m12 4 2.4 5 5.4.6-4 3.7 1.1 5.4L12 16l-4.9 2.7 1.1-5.4-4-3.7 5.4-.6z" />,
  minus: <path d="M5 12h14" />,
  close: <path d="M6 6l12 12M18 6 6 18" />,
  chevron: <path d="m6 9 6 6 6-6" />,
  check: <path d="m5 12.5 4.5 4.5L19 7.5" />,
  up: <path d="m6 15 6-6 6 6" />,
}
export type IconName = keyof typeof paths

/** A line icon, decorative: the button or link next to it carries the words. */
export function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name]}</svg>
  )
}

type OptionProps = { value?: string | number; disabled?: boolean; children?: ReactNode }

/** The <option> elements under a Select, through fragments and arrays, as value / text pairs. */
function optionsOf(children: ReactNode): { value: string; text: string; disabled: boolean }[] {
  const out: { value: string; text: string; disabled: boolean }[] = []
  Children.forEach(children, (child) => {
    if (!isValidElement<OptionProps>(child)) return
    if (child.type === Fragment) { out.push(...optionsOf(child.props.children)); return }
    if (child.type !== 'option') return
    const text = Children.toArray(child.props.children).join('')
    out.push({ value: String(child.props.value ?? text), text, disabled: !!child.props.disabled })
  })
  return out
}

/**
 * The app's dropdown: a 48 px field with one chevron that opens the choices in the app's own bottom sheet
 * (a centred dialog on a laptop), instead of the phone's native picker, which ignores the theme. Takes the
 * same <option> children as a select. A hidden native select keeps form checks (required) and the value.
 * The button comes first so a <label> around it opens the sheet; the sheet is portalled out of that label.
 * The sheet's title is `label`, else aria-label, else the text of the <label> around it.
 */
export function Select({ value, onChange, children, label, required, disabled, id, className, 'aria-label': ariaLabel }: {
  value: string | number; onChange: (value: string) => void; children: ReactNode; label?: string
  required?: boolean; disabled?: boolean; id?: string; className?: string; 'aria-label'?: string
}) {
  const [open, setOpen] = useState(false)
  const [title, setTitle] = useState('')
  const button = useRef<HTMLButtonElement>(null)
  const options = optionsOf(children)
  const current = options.find((o) => o.value === String(value))
  const listId = useId()

  const show = () => {
    const around = button.current?.closest('label')
    const text = around ? [...around.childNodes].filter((n) => n.nodeType === Node.TEXT_NODE).map((n) => n.textContent).join(' ').trim() : ''
    setTitle(label ?? ariaLabel ?? (text || 'Choose'))
    setOpen(true)
  }
  const choose = (v: string) => {
    setOpen(false)
    if (v !== String(value)) onChange(v)
    button.current?.focus()
  }

  return (
    <span className={`select${className ? ` ${className}` : ''}`}>
      <button ref={button} id={id} type="button" className="select-btn" disabled={disabled}
        aria-label={ariaLabel && `${ariaLabel}: ${current?.text || 'none chosen'}`}
        aria-haspopup="listbox" aria-expanded={open} onClick={show}>
        <span className={current?.value ? undefined : 'muted'}>{current?.text || 'Choose'}</span>
      </button>
      <select tabIndex={-1} aria-hidden="true" className="select-native" required={required} disabled={disabled}
        value={String(value)} onChange={(e) => onChange(e.target.value)}
        onFocus={() => button.current?.focus()}>
        {options.map((o) => <option key={o.value} value={o.value} disabled={o.disabled}>{o.text}</option>)}
      </select>
      <Icon name="chevron" size={18} />
      {createPortal(<Sheet open={open} title={title} onClose={() => setOpen(false)}>
        <ul className="choices" role="listbox" id={listId} aria-label={title}>
          {options.map((o) => (
            <li key={o.value} role="presentation">
              <button type="button" role="option" aria-selected={o.value === String(value)} disabled={o.disabled}
                autoFocus={o.value === String(value)} onClick={() => choose(o.value)}>
                <span>{o.text}</span>
                {o.value === String(value) && <Icon name="check" size={18} />}
              </button>
            </li>
          ))}
        </ul>
      </Sheet>, document.body)}
    </span>
  )
}

/** Which site you are on; choosing another opens its overview. */
export function SiteSelect({ sites, current, label }: { sites: ProjectSummary[]; current?: number; label?: string }) {
  return (
    <Select aria-label={label ?? 'Site'} value={current ?? ''} onChange={(v) => go(v ? `/p/${v}` : '/')}>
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
  const titleId = useId()
  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) d.showModal()
    if (!open && d.open) d.close()
  }, [open])
  return (
    // React passes a nested sheet's close event up through its parents (e.g. a Select's choices inside a
    // form sheet), so only this dialog's own close counts.
    <dialog ref={ref} className="sheet" aria-labelledby={titleId} onClose={(e) => { if (e.target === ref.current) onClose() }}
      onClick={(e) => { if (e.target === ref.current) onClose() }}>
      {open && (
        <>
          <div className="sheet-head">
            <div>{tag && <span className="small muted">{tag}</span>}<h2 id={titleId}>{title}</h2></div>
            <button type="button" className="close" aria-label="Close" onClick={onClose}><Icon name="close" /></button>
          </div>
          {children}
        </>
      )}
    </dialog>
  )
}
