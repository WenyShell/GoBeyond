function calendarDate(year, month, day) {
  const date = new Date(2000, 0, 1, 12)
  date.setFullYear(year, month, day)
  return date
}

export function formatCalendarDate(date) {
  const year = String(date.getFullYear()).padStart(4, '0')
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return [year, month, day].join('-')
}

export function parseCalendarDate(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null
  const [year, month, day] = value.split('-').map(Number)
  if (!year) return null
  const date = calendarDate(year, month - 1, day)
  return formatCalendarDate(date) === value ? date : null
}

export function addCalendarDays(date, days) {
  return calendarDate(date.getFullYear(), date.getMonth(), date.getDate() + days)
}

export function firstOfMonth(date, offset = 0) {
  return calendarDate(date.getFullYear(), date.getMonth() + offset, 1)
}

export function monthCells(date) {
  const start = firstOfMonth(date)
  const leading = start.getDay()
  const days = addCalendarDays(firstOfMonth(date, 1), -1).getDate()
  return Array.from({ length: Math.ceil((leading + days) / 7) * 7 }, (_, index) => {
    const day = index - leading + 1
    return day >= 1 && day <= days ? formatCalendarDate(addCalendarDays(start, day - 1)) : ''
  })
}

export function isSelectableDate(value, min = '') {
  return Boolean(parseCalendarDate(value)) && (!parseCalendarDate(min) || value >= min)
}
