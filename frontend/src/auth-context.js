// 内部响应元数据不进入业务DTO、JSON或持久化存储。
const contexts = new WeakMap()
const pattern = /^[A-Za-z0-9_-]{43}$/
export function validAuthContext(value) { return typeof value === 'string' && pattern.test(value) }
export function authContextOf(body) { return body && typeof body === 'object' ? contexts.get(body) : undefined }
export function withAuthContext(body, context) {
  if (!body || typeof body !== 'object' || !validAuthContext(context)) {
    throw Object.assign(new Error('无法确认响应所属的登录会话，请重新进入。'), { authContextInvalid: true })
  }
  contexts.set(body, context)
  return body
}
export function isAuthContextRead(url, method = 'GET') {
  if (method.toUpperCase() === 'POST' && /^\/api\/events\/[^/]+\/registrations\/cancel$/.test(String(url).split('?')[0])) return true
  return method.toUpperCase() === 'GET' && /^\/api\/(?:manager\/events\/[^/]+\/registrations(?:\/export)?|auth\/me|registrations\/me(?:\/[^/]+)?)$/.test(String(url).split('?')[0])
}

