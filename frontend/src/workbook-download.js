export const XLSX_TYPE = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

export async function readWorkbookResponse(response) {
  if (response.headers?.get('Content-Type')?.split(';')[0].trim().toLowerCase() !== XLSX_TYPE) {
    throw new Error('下载响应不是 Excel 文件，请重试。')
  }
  const disposition = response.headers?.get('Content-Disposition') || ''
  if (!/^attachment(?:;|$)/i.test(disposition)) throw new Error('下载文件名无效，请重试。')
  const utf8 = disposition.match(/(?:^|;)\s*filename\*=UTF-8''([^;]+)/i)
  const ascii = disposition.match(/(?:^|;)\s*filename=(?:"([^";]+)"|([^;]+))/i)
  let filename
  try { filename = utf8 ? decodeURIComponent(utf8[1].trim()) : (ascii?.[1] || ascii?.[2])?.trim() } catch { throw new Error('下载文件名无效，请重试。') }
  if (!filename || !/^(?:roster|活动名单)-[1-9][0-9]*-[0-9]{8}T[0-9]{9}Z\.xlsx$/.test(filename)) throw new Error('下载文件名无效，请重试。')
  const blob = await response.blob()
  if (!blob.size) throw new Error('下载文件为空，请重试。')
  return { blob, filename }
}

export function saveWorkbook({ blob, filename }) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  try {
    link.href = url
    link.download = filename
    document.body.appendChild(link)
    link.click()
  } finally {
    link.remove()
    // 下一任务释放，给浏览器读取下载目标的机会。
    setTimeout(() => URL.revokeObjectURL(url), 0)
  }
}
