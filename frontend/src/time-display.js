const partsFormatter = timeZone => new Intl.DateTimeFormat('en-GB', {
  timeZone, year: 'numeric', month: '2-digit', day: '2-digit',
  hour: '2-digit', minute: '2-digit', hourCycle: 'h23'
})

const beijingFormatter = partsFormatter('Asia/Shanghai')
const utcFormatter = partsFormatter('UTC')

function formatMinute(value, formatter) {
  if (!value) return ''
  const date = new Date(value)
  if (!Number.isFinite(date.getTime())) return ''
  const parts = Object.fromEntries(formatter.formatToParts(date).map(part => [part.type, part.value]))
  return `${parts.year}/${parts.month}/${parts.day} ${parts.hour}:${parts.minute}`
}

export const formatBeijingMinute = value => formatMinute(value, beijingFormatter)
export const formatUtcMinute = value => formatMinute(value, utcFormatter)
