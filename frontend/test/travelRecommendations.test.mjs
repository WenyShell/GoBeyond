import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'
import { h } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { parse } from '@vue/compiler-sfc'
import {
  changePreference, normalizePreferences, preferenceParams, readPreferences, savePreferences, summarizePreferences, syncPreferences
} from '../src/utils/preferences.js'
import { getFavorites, isFavorite, syncFavoriteAccount, toggleFavorite } from '../src/utils/favorites.js'
import {
  buildCompareRows, clearCompare, compareDrawerOpen, comparePrompt, compareTours, removeCompared, setCompareDrawer, toggleCompare
} from '../src/utils/compare.js'
import { normalizeRecommendations, recommendationReason, serializeTravelParams } from '../src/utils/recommendations.js'
import { normalizeDestination, normalizeTour } from '../src/utils/normalize.js'
import { normalizeAiCard } from '../src/utils/aiCards.js'
import { getOrCreateVisitorId, VISITOR_ID_KEY } from '../src/utils/travelStorage.js'

function memoryStorage() {
  const store = new Map()
  return {
    getItem: key => store.get(key) ?? null,
    setItem: (key, value) => store.set(key, String(value)),
    removeItem: key => store.delete(key)
  }
}

function login(storage, username) {
  storage.setItem('username', username)
  storage.setItem('token', 'token-' + username)
  storage.setItem('isLoggedIn', 'true')
}

function logout(storage) {
  for (const key of ['username', 'token', 'isLoggedIn']) storage.removeItem(key)
}

test('limits each multi-select group, maps catalog tags and omits unlimited filters', () => {
  const input = { tags: ['雪山高原', '海岛度假', '海岛度假', '古镇人文'], travelStyles: ['纯玩小团'], budgetLevel: 'all', daysRange: 'medium' }
  const preferences = normalizePreferences(input)
  assert.deepEqual(changePreference(preferences, 'tags', '热带秘境').tags, ['雪山高原', '海岛度假', '古镇人文'])
  assert.deepEqual(changePreference(preferences, 'tags', '海岛度假').tags, ['雪山高原', '古镇人文'])
  assert.deepEqual(preferenceParams(preferences), { tags: ['雪山', '海滩', '古镇'], travelStyles: ['纯玩团'], daysRange: 'medium' })
  assert.deepEqual(preferenceParams(normalizePreferences()), {})
})

test('holds a failed guest preference sync for the original account and retries', async () => {
  const storage = memoryStorage()
  let unavailable = true
  let saved
  const api = {
    async updateTravelPreferences(value) {
      if (unavailable) throw new Error('offline')
      saved = value
    },
    async getTravelPreferences() {
      return { preferences: saved && { preferredTags: ['山水'], budgetLevel: saved.budgetLevel } }
    }
  }
  savePreferences({ tags: ['山水自然'], budgetLevel: 'budget' }, storage)
  login(storage, 'A')
  assert.equal(await syncPreferences(api, storage), false)
  assert.deepEqual(readPreferences(storage).tags, ['山水自然'])
  login(storage, 'B')
  assert.deepEqual(readPreferences(storage).tags, [])
  login(storage, 'A')
  unavailable = false
  assert.equal(await syncPreferences(api, storage), true)
  assert.deepEqual(saved.tags, ['山水自然'])
  assert.deepEqual(readPreferences(storage).tags, ['山水自然'])
  logout(storage)
  assert.deepEqual(readPreferences(storage).tags, [])
})

test('omits common comparison rows and keeps meaningful zero values and known months', () => {
  clearCompare()
  const first = { id: 1, title: '九寨沟徒步', destinationName: '九寨沟', price: 920, childPrice: 0, rating: 4.5, days: 3 }
  const second = { id: '2', title: '大理湖畔', destinationName: '大理', price: 1800, childPrice: 500, rating: 4.9, days: 3 }
  assert.equal(toggleCompare(first), 'added')
  assert.equal(toggleCompare(second), 'added')
  assert.equal(toggleCompare({ id: 3, title: '南海' }), 'added')
  assert.equal(toggleCompare({ id: 4, title: '西湖' }), 'limit')
  removeCompared(3)
  assert.equal(compareTours.value.length, 2)
  setCompareDrawer(true)
  assert.equal(compareDrawerOpen.value, true)
  assert.match(comparePrompt(), /九寨沟徒步.+ID 1.+大理湖畔.+ID 2/)
  const rows = buildCompareRows([first, second], true)
  assert.equal(rows.some(row => row.key === 'duration'), false)
  assert.equal(rows.find(row => row.key === 'childPrice').values[0], '¥0')
  assert.deepEqual(rows.find(row => row.key === 'price').best, [true, false])
  assert.deepEqual(rows.find(row => row.key === 'rating').best, [false, true])
  assert.match(rows.find(row => row.key === 'months').values[0], /月/)
  removeCompared('1')
  removeCompared(2)
  assert.equal(compareDrawerOpen.value, false)
  clearCompare()
})

test('merges guest and legacy favorites once, merges the account server list, and isolates accounts', async () => {
  const storage = memoryStorage()
  toggleFavorite('tours', { id: 1, title: '游客收藏' }, storage)
  storage.setItem('gobeyond:favorites:A', JSON.stringify({ tours: [{ id: 2, title: '旧版收藏' }] }))
  login(storage, 'A')
  let synced
  const api = {
    async syncFavoritesApi(items) { synced = items },
    async getFavorites() {
      return [
        { targetType: 'tour', targetId: 1 },
        { targetType: 'tour', targetId: 2 },
        { targetType: 'destination', targetId: 3, targetName: '账号收藏' }
      ]
    }
  }
  assert.equal(await syncFavoriteAccount(api, storage), true)
  assert.deepEqual(synced.map(item => item.targetId), [1, 2])
  assert.deepEqual(getFavorites(storage).tours.map(item => item.title), ['游客收藏', '旧版收藏'])
  assert.equal(getFavorites(storage).destinations[0].title, '账号收藏')
  logout(storage)
  assert.equal(isFavorite('tours', 1, storage), false)
  login(storage, 'B')
  assert.deepEqual(getFavorites(storage), { tours: [], destinations: [] })
  login(storage, 'A')
  assert.equal(isFavorite('tours', 2, storage), true)
})

test('does not reverse a successful remote toggle after its response is lost', async () => {
  const storage = memoryStorage()
  let saved = false
  let attempts = 0
  login(storage, 'retry-user')
  const api = {
    async getFavorites() { return saved ? [{ targetType: 'tour', targetId: 7 }] : [] },
    async toggleFavoriteApi() {
      attempts++
      saved = !saved
      throw new Error('connection lost after write')
    }
  }
  await syncFavoriteAccount(api, storage)
  assert.equal(toggleFavorite('tours', { id: 7, title: '海岛' }, storage), true)
  assert.equal(await syncFavoriteAccount(api, storage), false)
  assert.equal(isFavorite('tours', 7, storage), true)
  assert.equal(await syncFavoriteAccount(api, storage), true)
  assert.equal(attempts, 1)
  assert.equal(isFavorite('tours', 7, storage), true)
})

test('leaves a guest merge pending on a failed sync and ignores a late response after switching accounts', async () => {
  const storage = memoryStorage()
  toggleFavorite('destinations', { id: 8, title: '古镇' }, storage)
  login(storage, 'old-account')
  let resolveImport
  const api = {
    syncFavoritesApi() { return new Promise(resolve => { resolveImport = resolve }) },
    async getFavorites() { return [{ targetType: 'destination', targetId: 8 }] }
  }
  const syncing = syncFavoriteAccount(api, storage)
  await Promise.resolve()
  login(storage, 'new-account')
  resolveImport()
  assert.equal(await syncing, false)
  assert.equal(isFavorite('destinations', 8, storage), false)
  login(storage, 'old-account')
  let uploaded
  assert.equal(await syncFavoriteAccount({ ...api, async syncFavoritesApi(items) { uploaded = items } }, storage), true)
  assert.deepEqual(uploaded, [{ targetType: 'destination', targetId: 8 }])
  assert.equal(isFavorite('destinations', 8, storage), true)
})

test('keeps real empty recommendation results distinct from invalid responses', () => {
  assert.deepEqual(normalizeRecommendations({ items: [], subtitle: '这一季', isPersonalized: true }, normalizeTour), {
    items: [], subtitle: '这一季', isPersonalized: true
  })
  assert.throws(() => normalizeRecommendations({ message: '服务暂不可用' }, normalizeTour), /无法读取/)
  const report = normalizeRecommendations({
    items: [{ tour: { id: 1, bookingCount: 7, viewCount: 67, reviewCount: 3 }, reasonText: '雨后看瀑布', reasonTone: 'accent' }]
  }, normalizeTour).items[0]
  assert.deepEqual(recommendationReason(report.recommendReason, report.reasonTone), { text: '雨后看瀑布', tone: 'accent' })
  assert.equal(report.sales, 7)
  assert.equal(report.viewCount, 67)
  assert.equal(report.reviewCount, 3)
  assert.equal(normalizeTour({ salesCount: 9 }).bookingCount, 9)
})

test('renders optional reasons as escaped single-line notes and limits assistant match tags', async () => {
  const source = await readFile(new URL('../src/components/RecommendationReason.vue', import.meta.url), 'utf8')
  const { template } = parse(source).descriptor
  const renderReason = (value, tone, quiet) => renderToString(h({
    template: template.content,
    setup: () => ({ reason: recommendationReason(value, tone), quiet })
  }))
  const result = await renderReason('初夏\n<看瀑布>', 'accent', false)
  assert.match(result, /class="recommendation-reason accent"/)
  assert.match(result, /初夏 &lt;看瀑布&gt;/)
  assert.doesNotMatch(await renderReason(null, '', false), /<p/)
  assert.match(await renderReason('山间避暑', 'accent', true), /quiet/)
  const { payload } = normalizeAiCard({ type: 'tour_list', data: [{ tourId: 8, recommendReason: '山间避暑', matchTags: ['夏天', '避暑', '摄影'] }] })
  assert.equal(payload.tours[0].id, 8)
  assert.equal(payload.tours[0].recommendReason, '山间避暑')
  assert.deepEqual(payload.tours[0].matchTags, ['夏天', '避暑'])
})

test('persists visitor id in storage and serializes multi-value recommendation params as CSV', () => {
  const storage = memoryStorage()
  const firstId = getOrCreateVisitorId(storage)
  assert.ok(firstId && firstId.length >= 8)
  assert.equal(storage.getItem(VISITOR_ID_KEY), firstId)
  assert.equal(getOrCreateVisitorId(storage), firstId)

  const params = serializeTravelParams({
    limit: 3,
    scene: 'home',
    excludeIds: [11, 22],
    tags: ['雪山', '海滩'],
    travelStyles: ['纯玩团'],
    budgetLevel: '',
    daysRange: null,
    emptyList: []
  })
  assert.deepEqual(params, {
    limit: 3,
    scene: 'home',
    excludeIds: '11,22',
    tags: '雪山,海滩',
    travelStyles: '纯玩团'
  })
})

test('batches offline favorite sync into chunks of 100 and normalizes snake_case recommendation fields', async () => {
  const storage = memoryStorage()
  for (let i = 1; i <= 105; i++) {
    toggleFavorite('tours', { id: i, title: `线路 ${i}` }, storage)
  }
  login(storage, 'batch-user')
  const batchSizes = []
  const api = {
    async syncFavoritesApi(items) {
      batchSizes.push(items.length)
    },
    async getFavorites() {
      return { tours: Array.from({ length: 105 }, (_, i) => ({ id: i + 1, title: `线路 ${i + 1}` })), destinations: [] }
    }
  }
  assert.equal(await syncFavoriteAccount(api, storage), true)
  assert.deepEqual(batchSizes, [100, 5])

  const tour = normalizeTour({
    id: 9,
    booking_count: 18,
    view_count: 240,
    review_count: 6,
    recommend_reason: '适合初秋轻徒步',
    reason_tone: 'accent',
    match_tags: ['雪山', '纯玩团']
  })
  assert.equal(tour.bookingCount, 18)
  assert.equal(tour.viewCount, 240)
  assert.equal(tour.reviewCount, 6)
  assert.equal(tour.recommendReason, '适合初秋轻徒步')
  assert.equal(tour.reasonTone, 'accent')
  assert.deepEqual(tour.matchTags, ['雪山', '纯玩团'])

  const dest = normalizeDestination({
    id: 4,
    name: '香格里拉',
    reasonText: '高海拔湖泊与草甸相近',
    reason_tone: 'brand',
    match_tags: ['高原']
  })
  assert.equal(dest.recommendReason, '高海拔湖泊与草甸相近')
  assert.equal(dest.reasonTone, 'brand')
  assert.deepEqual(dest.matchTags, ['高原'])

  assert.equal(summarizePreferences(normalizePreferences()), '')
  assert.equal(
    summarizePreferences({ tags: ['雪山高原'], budgetLevel: 'comfort', daysRange: 'medium', travelStyles: ['纯玩小团'] }),
    '雪山高原 · ¥2000–5000 · 4–6天假期 · 纯玩小团'
  )
})

test('enforces global overlay z-index hierarchy and teleports expanded AI drawer to body', async () => {
  const read = rel => readFile(new URL(rel, import.meta.url), 'utf8')
  const [styles, compareBar, appVue, header, prefDrawer, compareDrawer, aiAssistant, datePicker, homeVue] = await Promise.all([
    read('../src/assets/styles/index.css'),
    read('../src/components/CompareBar.vue'),
    read('../src/App.vue'),
    read('../src/components/Header.vue'),
    read('../src/components/TravelPreferenceDrawer.vue'),
    read('../src/components/CompareDrawer.vue'),
    read('../src/components/AiAssistant.vue'),
    read('../src/components/ui/DatePicker.vue'),
    read('../src/views/Home.vue')
  ])

  const token = name => Number(styles.match(new RegExp(`${name}:\\s*(\\d+)`))?.[1])
  const ladder = {
    compareBar: token('--z-compare-bar'),
    backTop: token('--z-back-top'),
    aiLauncher: token('--z-ai-launcher'),
    header: token('--z-header'),
    preferencesDrawer: token('--z-preferences-drawer'),
    compareDrawer: token('--z-compare-drawer'),
    aiBackdrop: token('--z-ai-backdrop'),
    aiDrawer: token('--z-ai-drawer'),
    datePicker: Number(datePicker.match(/z-index:\s*(\d+)/)?.[1])
  }

  assert.deepEqual(ladder, {
    compareBar: 950,
    backTop: 960,
    aiLauncher: 970,
    header: 1000,
    preferencesDrawer: 2200,
    compareDrawer: 2400,
    aiBackdrop: 2800,
    aiDrawer: 2810,
    datePicker: 10010
  })

  assert.match(compareBar, /z-index:\s*var\(--z-compare-bar,\s*950\)/)
  assert.match(appVue, /z-index:\s*var\(--z-back-top,\s*960\)/)
  assert.match(header, /z-index:\s*var\(--z-header,\s*1000\)/)
  assert.match(prefDrawer, /z-index:\s*var\(--z-preferences-drawer,\s*2200\)/)
  assert.match(compareDrawer, /z-index:\s*var\(--z-compare-drawer,\s*2400\)/)
  assert.match(aiAssistant, /\.ai-launcher\s*\{[^}]*z-index:\s*var\(--z-ai-launcher,\s*970\)/s)
  assert.match(aiAssistant, /\.ai-drawer\s*\{[^}]*z-index:\s*var\(--z-ai-drawer,\s*2810\)/s)
  assert.match(aiAssistant, /<Teleport to="body">[\s\S]*'ai-drawer'[\s\S]*<\/Teleport>/)
  assert.match(homeVue, /\.recommendation-layout\s*>\s*:not\(:first-child\)\s*:deep\(h3\)\s*\{[^}]*text-wrap:\s*balance/s)
})
