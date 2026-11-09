export function authFailureMessage(status) {
  if (status === 401) return '请登录后继续。'
  if (status === 403) return '当前账号无权执行该操作。'
  return '无法读取当前登录身份。'
}

export function shouldClearIdentity(status) {
  return status === 401
}
