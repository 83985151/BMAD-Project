const contexts = new WeakMap()
const pattern = /^[A-Za-z0-9_-]{43}$/
export function validAuthContext(value) { return typeof value === 'string' && pattern.test(value) }
export function authContextOf(body) { return body && typeof body === 'object' ? contexts.get(body) : undefined }
export function withAuthContext(body, context) { if (!body || typeof body !== 'object' || !validAuthContext(context)) throw Object.assign(new Error('无法确认响应所属的登录会话，请重新进入。'), { authContextInvalid: true }); contexts.set(body, context); return body }
export function isAuthContextRead(url, method = 'GET') { const path=String(url).split('?')[0]; if(method.toUpperCase()==='POST' && path.includes('/api/events/') && path.endsWith('/registrations/cancel')) return true; return method.toUpperCase()==='GET' && (path.endsWith('/auth/me') || path.includes('/registrations/me') || path.includes('/manager/events/') && (path.endsWith('/registrations') || path.endsWith('/registrations/export'))) }
