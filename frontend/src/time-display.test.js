import { expect, test } from 'vitest'
import { formatBeijingMinute, formatUtcMinute } from './time-display.js'

test('formats Beijing and UTC instants to the minute without seconds', () => {
  const instant = '2026-12-03T14:20:47.249Z'
  expect(formatBeijingMinute(instant)).toBe('2026/12/03 22:20')
  expect(formatUtcMinute(instant)).toBe('2026/12/03 14:20')
})
