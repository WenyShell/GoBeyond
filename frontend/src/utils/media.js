export const FALLBACK_TRAVEL_IMAGE = '/images/fallback-travel.svg'

export function resolveImageUrl(src) {
  if (typeof src !== 'string') return FALLBACK_TRAVEL_IMAGE
  const trimmed = src.trim()
  if (!trimmed) return FALLBACK_TRAVEL_IMAGE
  return trimmed
}

export function handleImageError(event) {
  const img = event?.target
  if (!img || img.dataset?.fallbackApplied === '1') return
  img.dataset.fallbackApplied = '1'
  img.src = FALLBACK_TRAVEL_IMAGE
}
