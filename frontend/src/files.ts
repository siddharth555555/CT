/**
 * File helpers shared by proof photos (attachments.tsx) and the document vault: photos shrink in the
 * browser before upload, so they go quickly on mobile data, and files are fetched with the token
 * (blob URLs) because the API never serves them publicly.
 */
import { useEffect, useState } from 'react'
import { api, type Attachment } from './api'

/** Longest side of an uploaded photo, in pixels: plenty to read a bill or count bags. */
const MAX_SIDE = 1600
const JPEG_QUALITY = 0.8
/** What the backend accepts (config `attachment.types`); the backend checks the bytes again. */
export const ACCEPT = 'image/jpeg,image/png,image/webp,application/pdf'

/**
 * A phone photo as a JPEG of at most 1600 px. Keeps the original when that isn't smaller, or when the
 * browser can't read it (PDFs, or HEIC on some browsers, which the backend then turns down).
 */
export async function shrink(file: File): Promise<{ blob: Blob; name: string }> {
  const original = { blob: file as Blob, name: file.name }
  if (!file.type.startsWith('image/')) return original
  try {
    const bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
    const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height))
    const canvas = document.createElement('canvas')
    canvas.width = Math.round(bitmap.width * scale)
    canvas.height = Math.round(bitmap.height * scale)
    const ctx = canvas.getContext('2d')
    if (!ctx) return original
    ctx.fillStyle = '#fff' // JPEG has no transparency
    ctx.fillRect(0, 0, canvas.width, canvas.height)
    ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
    bitmap.close()
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', JPEG_QUALITY))
    if (!blob || blob.size >= file.size) return original
    return { blob, name: `${file.name.replace(/\.[^.]+$/, '') || 'photo'}.jpg` }
  } catch {
    return original
  }
}

/** A blob URL for one attachment, freed when the component goes away. */
export function useFileUrl(projectId: number, id: number, load = true): { url?: string; failed: boolean } {
  const [state, setState] = useState<{ id: number; url?: string; failed: boolean }>()
  useEffect(() => {
    if (!load) return
    let live = true
    let made: string | undefined
    api.file(projectId, id).then(
      (blob) => {
        if (!live) return
        made = URL.createObjectURL(blob)
        setState({ id, url: made, failed: false })
      },
      () => { if (live) setState({ id, failed: true }) },
    )
    return () => {
      live = false
      if (made) URL.revokeObjectURL(made)
    }
  }, [projectId, id, load])
  return state?.id === id ? { url: state.url, failed: state.failed } : { failed: false }
}

export const isImage = (a: Pick<Attachment, 'contentType'>) => a.contentType.startsWith('image/')

