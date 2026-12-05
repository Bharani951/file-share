// "48.2 MB", "812 KB", "3 KB": sizes the way people say them (1 KB = 1024 bytes).
export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  const units = ['KB', 'MB', 'GB']
  let value = bytes / 1024
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit++
  }
  return `${value < 10 && unit > 0 ? value.toFixed(1) : Math.round(value)} ${units[unit]}`
}

// "PDF" from "q3-report.pdf". Shown in the little file chip.
export function fileExtension(name: string): string {
  const dot = name.lastIndexOf('.')
  return dot > 0 ? name.slice(dot + 1).toUpperCase() : 'FILE'
}

// The human name of a content type, for the download page.
export function typeLabel(contentType: string): string {
  const labels: Record<string, string> = {
    'application/pdf': 'PDF document',
    'image/jpeg': 'JPEG image',
    'image/png': 'PNG image',
    'image/webp': 'WebP image',
    'text/plain': 'Text file',
    'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'Word document',
    'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet': 'Excel spreadsheet',
    'application/vnd.openxmlformats-officedocument.presentationml.presentation': 'PowerPoint deck',
  }
  return labels[contentType] ?? contentType
}

// 17952 → "04:59:12" (the live countdown).
export function formatCountdown(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  const pad = (n: number) => String(n).padStart(2, '0')
  const days = Math.floor(s / 86_400)
  const clock = `${pad(Math.floor((s % 86_400) / 3600))}:${pad(Math.floor((s % 3600) / 60))}:${pad(s % 60)}`
  return days > 0 ? `${days}d ${clock}` : clock
}

// 87000 → "1 d 0 h", 15120 → "4 h 12 m", 50 → "< 1 m" (the table's "Time left").
export function formatTimeLeft(totalSeconds: number): string {
  const s = Math.max(0, Math.floor(totalSeconds))
  const d = Math.floor(s / 86_400)
  const h = Math.floor((s % 86_400) / 3600)
  const m = Math.floor((s % 3600) / 60)
  if (d > 0) return `${d} d ${h} h`
  if (h > 0) return `${h} h ${m} m`
  if (m > 0) return `${m} m`
  return '< 1 m'
}

// "About 5 hours", "About 2 days": the gentle version under the countdown.
export function formatAbout(totalSeconds: number): string {
  const hours = totalSeconds / 3600
  if (hours >= 36) return `About ${Math.round(hours / 24)} days`
  if (hours >= 1.5) return `About ${Math.round(hours)} hours`
  if (hours >= 0.75) return 'About 1 hour'
  const minutes = Math.max(1, Math.round(totalSeconds / 60))
  return `About ${minutes} minute${minutes === 1 ? '' : 's'}`
}

// "20 Nov, 2:30 pm" in the user's own language and time zone.
const dateTime = new Intl.DateTimeFormat(undefined, {
  day: 'numeric',
  month: 'short',
  hour: 'numeric',
  minute: '2-digit',
})

export function formatDateTime(iso: string): string {
  return dateTime.format(new Date(iso))
}

// "1 hour", "1 day", "7 days" from an upload's created → expires span.
export function formatLifetime(createdIso: string, expiresIso: string): string {
  const hours = Math.round((Date.parse(expiresIso) - Date.parse(createdIso)) / 3_600_000)
  if (hours < 24) return hours === 1 ? '1 hour' : `${hours} hours`
  const days = Math.round(hours / 24)
  return days === 1 ? '1 day' : `${days} days`
}