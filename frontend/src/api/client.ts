export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

export async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers || {})
    },
    ...init
  })
  const json = (await res.json()) as ApiResponse<T>
  if (!res.ok || json.code !== 0) {
    throw new Error(json.message || `请求失败 (${res.status})`)
  }
  return json.data
}

export const get = <T>(url: string) => request<T>(url)

export const post = <T>(url: string, body?: unknown) =>
  request<T>(url, {
    method: 'POST',
    body: body === undefined ? undefined : JSON.stringify(body)
  })

export const put = <T>(url: string, body?: unknown) =>
  request<T>(url, {
    method: 'PUT',
    body: body === undefined ? undefined : JSON.stringify(body)
  })

export const del = <T>(url: string) =>
  request<T>(url, { method: 'DELETE' })
