import assert from 'node:assert/strict'
import test from 'node:test'
import {
  addCalendarDays,
  firstOfMonth,
  formatCalendarDate,
  isSelectableDate,
  monthCells,
  parseCalendarDate
} from '../src/utils/calendarDate.js'
import { normalizeAiCard } from '../src/utils/aiCards.js'
import { createInquiryPayload } from '../src/utils/inquiry.js'

test('calendar dates round-trip as local calendar days', () => {
  assert.equal(formatCalendarDate(new Date(2027, 0, 15, 0, 5)), '2027-01-15')
  assert.equal(formatCalendarDate(parseCalendarDate('2028-02-29')), '2028-02-29')
  for (const value of ['2027-02-29', '2027-04-31', '2027-1-15', '2027-01-15Z', '0000-01-01']) {
    assert.equal(parseCalendarDate(value), null)
  }
})

test('calendar days and months roll over the year without UTC conversion', () => {
  const date = parseCalendarDate('2026-12-28')
  assert.equal(formatCalendarDate(addCalendarDays(date, 7)), '2027-01-04')
  assert.equal(formatCalendarDate(firstOfMonth(date, 1)), '2027-01-01')
  const cells = monthCells(firstOfMonth(date, 1))
  assert.deepEqual(cells.slice(0, 7), ['', '', '', '', '', '2027-01-01', '2027-01-02'])
  assert.equal(cells[35], '2027-01-31')
})

test('minimum is inclusive and applies to any day or quick action', () => {
  const min = '2027-01-15'
  assert.equal(isSelectableDate('2027-01-14', min), false)
  assert.equal(isSelectableDate(min, min), true)
  assert.equal(isSelectableDate('2027-01-22', min), true)
  assert.equal(isSelectableDate('', min), false)
  assert.equal(isSelectableDate('2026-12-28'), true)
})

test('assistant order draft and inquiry payload preserve the chosen date string', () => {
  const date = '2027-01-15'
  const order = normalizeAiCard({ type: 'order_draft', payload: { departure_date: date } })
  assert.equal(order.form.departureDate, date)

  const inquiry = {
    name: '旅行者', phone: '13812345678', type: 'product', content: '想了解路线',
    email: '', destination: '', budget: '', peopleCount: '', travelDate: date
  }
  assert.equal(createInquiryPayload(inquiry).travelDate, date)
  assert.equal(Object.hasOwn(createInquiryPayload({ ...inquiry, travelDate: '' }), 'travelDate'), false)
})
