import { inquirySourceId } from '../router/inquiryReturn.js'

const pages = new Set(['/', '/tours', '/destinations', '/about', '/contact', '/profile'])
const blockedQueryKeys = new Set(['__proto__', 'constructor', 'prototype'])

/**
 * 将助理返回的路径和参数解析为白名单内的站内链接。
 * @param {object} router 当前 Vue Router。
 * @param {string|object} link 路径或带标签的链接对象。
 * @returns {object|null} 路由无效时返回空值，忽略不支持的查询参数。
 */
export function resolveAiPageLink(router, link) {
  const value = typeof link === 'string' ? { path: link } : link
  if (typeof value?.path !== 'string') return null
  const match = /^(\/[^?#]*)(?:\?[^#]*)?(?:#(?:inquiry|booking))?$/.exec(value.path)
  if (!match || match[0] !== value.path) return null
  const path = match[1]
  const detail = /^\/(tour|destination)\/(\d+)$/.exec(path)
  if (!pages.has(path) && !inquirySourceId(detail?.[2])) return null

  const resolved = router.resolve({ path })
  if (!resolved.matched.length || resolved.path !== path) return null
  const url = new URL(value.path, 'https://gobeyond.invalid')
  const query = Object.create(null)
  for (const key of url.searchParams.keys()) {
    if (blockedQueryKeys.has(key) || Object.hasOwn(query, key)) continue
    const values = url.searchParams.getAll(key)
    query[key] = values.length > 1 ? values : values[0]
  }
  const scalar = item => item === null || ['string', 'number', 'boolean'].includes(typeof item)
  const stringify = item => item === null ? null : String(item)
  for (const [key, entry] of Object.entries(value.query || {})) {
    if (blockedQueryKeys.has(key)) continue
    if (Array.isArray(entry)) query[key] = entry.filter(scalar).map(stringify)
    else if (scalar(entry)) query[key] = stringify(entry)
  }
  const destination = { path, query, hash: url.hash }
  return { destination, label: value.label || value.title || '查看相关页面' }
}
