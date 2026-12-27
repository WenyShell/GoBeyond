import assert from 'node:assert/strict'
import test from 'node:test'
import { createMemoryHistory, createRouter } from 'vue-router'
import { itineraryToText, normalizeAiCard, savePackingChecks } from '../src/utils/aiCards.js'
import { resolveAiPageLink } from '../src/utils/aiNavigation.js'
import { renderAssistantMarkdown } from '../src/utils/markdown.js'

test('renders Markdown emphasis, nested lists, tables and quotes', () => {
  const html = renderAssistantMarkdown([
    '# 川西行程',
    '',
    '**重点**与*备注*',
    '',
    '1. 第一天',
    '   - 带上 `雨具`',
    '',
    '> 留意天气',
    '',
    '| 项目 | 金额 |',
    '| --- | --- |',
    '| 交通 | 300 元 |'
  ].join('\n'))
  assert.match(html, /<h1>川西行程<\/h1>/)
  assert.match(html, /<strong>重点<\/strong>与<em>备注<\/em>/)
  assert.match(html, /<ol>.*<ul>.*<code>雨具<\/code>/s)
  assert.match(html, /<blockquote>.*留意天气.*<\/blockquote>/s)
  assert.match(html, /class="ai-table-scroll".*<table>.*<td>300 元<\/td>/s)
})

test('escapes raw HTML and rejects unsafe Markdown URLs', () => {
  const html = renderAssistantMarkdown([
    '<img src=x onerror=alert(1)>',
    '<svg onload=alert(1)>',
    '[a](javascript:alert(1))',
    '[a](java&#x73;cript:alert(1))',
    '[a](java&#x09;script:alert(1))',
    '[a](data:text/html;base64,abc)',
    '[a](vbscript:foo)',
    '![a](https://example.net/tracker.png)',
    '[安全](https://example.net/guide)',
    '[站内](/tours)',
    '[外链](//example.net/guide)'
  ].join('\n\n'))
  assert.match(html, /&lt;img src=x/)
  assert.doesNotMatch(html, /<(img|svg)|href="(?:javascript|data|vbscript):/i)
  assert.deepEqual([...html.matchAll(/<a href="([^"]+)"/g)].map(match => match[1]), [
    'https://example.net/guide', '/tours', '//example.net/guide'
  ])
  assert.match(html, /href="https:\/\/example.net\/guide" target="_blank" rel="noopener noreferrer"/)
  assert.match(html, /href="\/\/example.net\/guide" target="_blank" rel="noopener noreferrer"/)
})

test('normalizes a custom itinerary envelope and formats a plain text copy', () => {
  const card = normalizeAiCard({
    cardType: 'custom_itinerary',
    title: '川西五日',
    data: {
      days: 5,
      peopleCount: 2,
      totalBudget: 4600,
      budgetBreakdown: { transport: 1200, 住宿: 1600 },
      dailyPlan: [{ day: 1, title: '成都到康定', morning: ['出发', '取车'], noon: '午饭', afternoon: '游览', evening: '晚饭', accommodation: '康定' }]
    }
  })
  assert.equal(card.payload.title, '川西五日')
  assert.equal(card.inquiryDraft, null)
  assert.deepEqual(card.payload.budgetBreakdown, [{ label: '交通', amount: '1200' }, { label: '住宿', amount: '1600' }])
  assert.match(itineraryToText(card.payload), /^川西五日\n5 天 \/ 2 人 \/ 总预算：¥4600/)
  assert.match(itineraryToText(card.payload), /早上：出发、取车\n中午：午饭\n下午：游览\n晚上：晚饭\n住宿：康定/)
})

test('normalizes checklist groups, persists by card ID and tolerates unavailable storage', (t) => {
  const data = new Map()
  const previousStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem: key => data.get(key),
    setItem: (key, value) => data.set(key, value)
  } })
  t.after(() => {
    if (previousStorage) Object.defineProperty(globalThis, 'localStorage', previousStorage)
    else delete globalThis.localStorage
  })
  const raw = {
    type: 'packing_checklist',
    id: 'packing-1',
    payload: { categories: [{ name: '证件', items: ['身份证', '身份证', { id: 7, name: '学生证' }] }] }
  }
  const card = normalizeAiCard(raw)
  const items = card.payload.groups[0].items
  assert.deepEqual(items.map(item => item.text), ['身份证', '身份证', '学生证'])
  assert.equal(new Set(items.map(item => item.key)).size, 3)
  card.checkedItems = [items[0].key, items[2].key]
  savePackingChecks(card)
  assert.deepEqual(normalizeAiCard(raw).checkedItems, card.checkedItems)
  assert.deepEqual(normalizeAiCard({ ...raw, id: 'packing-2' }).checkedItems, [])
  assert.deepEqual(normalizeAiCard({ ...raw, id: undefined }).checkedItems, [])
  assert.deepEqual(normalizeAiCard({
    type: 'packing_checklist',
    data: { categories: { 衣物: ['外套'] } }
  }).payload.groups.map(group => group.label), ['衣物'])
  localStorage.getItem = () => { throw new Error('blocked') }
  localStorage.setItem = () => { throw new Error('blocked') }
  assert.deepEqual(normalizeAiCard(raw).checkedItems, [])
  assert.doesNotThrow(() => savePackingChecks(card))
})

test('resolves matched internal page links and retains safe query values', () => {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: ['/tours', '/tour/:id', '/login'].map(path => ({ path, component: {} }))
  })
  const link = resolveAiPageLink(router, {
    path: '/tours?maxDays=8',
    query: JSON.parse('{"q":"川西","maxDays":5,"tagId":["1","2"],"__proto__":"blocked"}'),
    label: '查看线路'
  })
  assert.equal(link.label, '查看线路')
  assert.equal(router.resolve(link.destination).fullPath, '/tours?maxDays=5&q=%E5%B7%9D%E8%A5%BF&tagId=1&tagId=2')
  assert.equal(router.resolve(resolveAiPageLink(router, '/tour/12#inquiry').destination).fullPath, '/tour/12#inquiry')
  for (const unsafe of ['https://example.net', '//example.net', '/\\example.net', '/unknown', '/tour/0', '/tour/%2F', '/login?redirect=https://example.net']) {
    assert.equal(resolveAiPageLink(router, unsafe), null)
  }
})

test('formats meal JSON in daily activities and plain text copies', () => {
  const { payload } = normalizeAiCard({
    type: 'custom_itinerary',
    payload: { dailyPlan: [{
      morning: '  成都出发  ',
      afternoon: ['继续赶路', '{"lunch":false,"dinner":false,"breakfast":false}'],
      evening: '{"lunch": true, "dinner": false, "breakfast": true}',
      tip: ['{"breakfast":false,"dinner":true}', '{"lunch":', '{"breakfast":"false"}', '带上雨具']
    }] }
  })
  assert.deepEqual(payload.dailyPlan[0].activities, [
    { label: '早上', text: '成都出发' },
    { label: '下午', text: '继续赶路、餐饮自理' },
    { label: '晚上', text: '含早餐、午餐' },
    { label: '提示', text: '含晚餐、带上雨具' }
  ])
  const copy = itineraryToText(payload)
  assert.match(copy, /晚上：含早餐、午餐/)
  assert.doesNotMatch(copy, /\{|breakfast|lunch|dinner/)
})
