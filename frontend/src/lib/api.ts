import { queryOptions } from '@tanstack/react-query'

// Where the Spring Boot API lives. Override it with a .env file (VITE_API_URL=...).
export const API_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080'

// ---------- Types: the shape of the JSON our backend sends ----------

export type Expiry = '1h' | '1d' | '7d'
export type DownloadLimit = '1' | '5' | 'unlimited'

/** POST /api/files → 201 */
export type UploadResult = {
  code: string
  url: string // the share link, e.g. http://localhost:3000/f/aB3x9Kp2Qw
  deleteCode: string // shown once, never stored on the server in plain text
  name: string
  size: number
  type: string
  expiresAt: string
  maxDownloads: number | null // null = unlimited
}

/** GET /api/files/{code} → 200 */
export type FileInfo = {
  name: string
  size: number
  type: string
  createdAt: string
  expiresAt: string
  secondsLeft: number
  maxDownloads: number | null
  downloadsLeft: number | null
}

export type UploadInput = {
  file: File
  expiry: Expiry
  maxDownloads: DownloadLimit
}

export type UploadProgress = { loaded: number; total: number }

// Spring Boot sends errors as "Problem Details" JSON (RFC 9457).
type ProblemDetail = {
  title?: string
  detail?: string
  fileName?: string
  errors?: Record<string, string>
}

/** "http" = the server answered with an error; "network" = no answer; "abort" = we cancelled. */
export type ErrorKind = 'http' | 'network' | 'abort'

export class ApiError extends Error {
  status: number
  title: string
  kind: ErrorKind
  fileName?: string

  constructor(message: string, status: number, title: string, kind: ErrorKind = 'http', fileName?: string) {
    super(message)
    this.status = status
    this.title = title
    this.kind = kind
    this.fileName = fileName
  }
}

function toApiError(status: number, problem: ProblemDetail | null): ApiError {
  return new ApiError(
    problem?.detail ?? `Request failed with status ${status}`,
    status,
    problem?.title ?? 'Something went wrong',
    'http',
    problem?.fileName,
  )
}

/** 404 = never existed (or long gone), 410 = existed but expired or deleted. */
export function isGone(error: unknown): error is ApiError {
  return error instanceof ApiError && (error.status === 404 || error.status === 410)
}

// ---------- One function that every JSON call goes through ----------

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(`${API_URL}${path}`, init)
  } catch {
    throw new ApiError('Check that the backend is running, then try again.', 0, 'Can’t reach the server', 'network')
  }

  if (!response.ok) {
    const problem = (await response.json().catch(() => null)) as ProblemDetail | null
    throw toApiError(response.status, problem)
  }

  if (response.status === 204) return undefined as T // 204 = success with no body
  return (await response.json()) as T
}

// ---------- Upload: XMLHttpRequest, because fetch can't report upload progress ----------

function uploadFile(
  input: UploadInput,
  options: { onProgress?: (progress: UploadProgress) => void; signal?: AbortSignal } = {},
): Promise<UploadResult> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    xhr.open('POST', `${API_URL}/api/files`)
    xhr.responseType = 'json'

    // Fires many times while the browser sends the file.
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable) options.onProgress?.({ loaded: event.loaded, total: event.total })
    }

    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) {
        resolve(xhr.response as UploadResult)
      } else {
        reject(toApiError(xhr.status, xhr.response as ProblemDetail | null))
      }
    }
    xhr.onerror = () =>
      reject(new ApiError('Check that the backend is running, then try again.', 0, 'Can’t reach the server', 'network'))
    xhr.onabort = () =>
      reject(new ApiError('Nothing was saved. Choose the file again to start over.', 0, 'Upload cancelled', 'abort'))

    options.signal?.addEventListener('abort', () => xhr.abort())

    // multipart/form-data: the browser sets the Content-Type header (with the boundary) itself.
    const body = new FormData()
    body.append('file', input.file)
    body.append('expiry', input.expiry)
    body.append('maxDownloads', input.maxDownloads)
    xhr.send(body)
  })
}

// ---------- The API: one function per backend endpoint ----------

const path = (code: string) => `/api/files/${encodeURIComponent(code)}`

export const api = {
  ping: () => request<{ status: string }>('/api/ping'),

  uploadFile,

  getFile: (code: string) => request<FileInfo>(path(code)),

  deleteFile: (code: string, deleteCode: string) =>
    request<void>(path(code), { method: 'DELETE', headers: { 'X-Delete-Code': deleteCode } }),

  /** Not fetched with JavaScript: the browser opens this URL and saves the file itself. */
  downloadUrl: (code: string) => `${API_URL}${path(code)}/download`,
}

// ---------- Query keys and options ----------

export const fileKeys = {
  all: ['files'] as const,
  detail: (code: string) => ['files', code] as const,
}

export const fileInfoQueryOptions = (code: string) =>
  queryOptions({
    queryKey: fileKeys.detail(code),
    queryFn: () => api.getFile(code),
    refetchInterval: 30_000, // someone else may download: refresh "downloads left"
    // Don't retry a 404 or 410: the answer won't change.
    retry: (failureCount, error) => !isGone(error) && failureCount < 2,
  })