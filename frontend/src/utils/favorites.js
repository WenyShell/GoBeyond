import { resolveImageUrl } from './media.js'

const STORAGE_PREFIX = 'gobeyond:favorites:'

function getStorage(customStorage) {
  if (customStorage) return customStorage
  if (typeof window !== 'undefined' && window.localStorage) return window.localStorage
  return null
}

export function getFavoriteStorageKey(customStorage) {
  const storage = getStorage(customStorage)
  const username = storage?.getItem?.('username')?.trim()
  const isLoggedIn = storage?.getItem?.('isLoggedIn') === 'true' && Boolean(storage?.getItem?.('token'))
  return `${STORAGE_PREFIX}${isLoggedIn && username ? username : 'guest'}`
}

export function getFavorites(customStorage) {
  const storage = getStorage(customStorage)
  if (!storage) return { tours: [], destinations: [] }
  try {
    const raw = storage.getItem(getFavoriteStorageKey(storage))
    if (!raw) return { tours: [], destinations: [] }
    const parsed = JSON.parse(raw)
    return {
      tours: Array.isArray(parsed?.tours) ? parsed.tours : [],
      destinations: Array.isArray(parsed?.destinations) ? parsed.destinations : []
    }
  } catch {
    return { tours: [], destinations: [] }
  }
}

function saveFavorites(data, customStorage) {
  const storage = getStorage(customStorage)
  if (!storage) return
  try {
    storage.setItem(getFavoriteStorageKey(storage), JSON.stringify(data))
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new Event('favorites-changed'))
    }
  } catch {
    // Ignore storage quota errors gracefully
  }
}

export function isFavorite(type, id, customStorage) {
  const bucket = type === 'destinations' ? 'destinations' : 'tours'
  const list = getFavorites(customStorage)[bucket]
  return list.some(item => String(item.id) === String(id))
}

export function toggleFavorite(type, item, customStorage) {
  if (!item || item.id == null) return false
  const bucket = type === 'destinations' ? 'destinations' : 'tours'
  const current = getFavorites(customStorage)
  const list = current[bucket]
  const existsIdx = list.findIndex(entry => String(entry.id) === String(item.id))

  if (existsIdx >= 0) {
    list.splice(existsIdx, 1)
    saveFavorites(current, customStorage)
    return false
  }

  const snapshot = {
    id: item.id,
    title: item.title || item.name || '精选推荐',
    image: resolveImageUrl(item.image || item.coverImage),
    price: Number(item.price) || 0,
    rating: Number(item.rating) || 4.8,
    meta: bucket === 'tours' ? (item.duration || '多日游') : (item.location || item.bestTime || ''),
    savedAt: new Date().toISOString()
  }
  list.unshift(snapshot)
  saveFavorites(current, customStorage)
  return true
}

export function removeFavorite(type, id, customStorage) {
  const bucket = type === 'destinations' ? 'destinations' : 'tours'
  const current = getFavorites(customStorage)
  current[bucket] = current[bucket].filter(entry => String(entry.id) !== String(id))
  saveFavorites(current, customStorage)
  return current
}

export function getFavoritesCount(customStorage) {
  const data = getFavorites(customStorage)
  return data.tours.length + data.destinations.length
}
