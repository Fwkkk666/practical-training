import { expect, it } from 'vitest'
import { direction, money, pct } from './model'

it('renders decimal rates without treating missing observations as zero', () => {
  expect(pct('0.0500000000000000')).toBe('+5.00%')
  expect(pct('-0.0100000000000000')).toBe('-1.00%')
  expect(pct('0.1', false)).toBe('10.00%')
  expect(pct(null)).toBe('—')
  expect(pct('0')).toBe('0.00%')
  expect(direction(null)).toBe('')
})

it('groups yuan while retaining cents', () => {
  expect(money('100000.00')).toBe('100,000')
  expect(money('100000000000000.01')).toBe('100,000,000,000,000.01')
  expect(money('9999999999999999.99')).toBe('9,999,999,999,999,999.99')
  expect(money('10000.10')).toBe('10,000.10')
  expect(money('9999.99')).toBe('9,999.99')
})
