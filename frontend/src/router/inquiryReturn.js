
export const inquiryHash = '#inquiry'
export const bookingHash = '#booking'

/**
 * 校验查询或路由提供的正整数详情 ID。
 * @param {string|number} id 原始 ID。
 * @returns {number|null} 无效或超出整数范围时返回空值。
 */
export function inquirySourceId(id) {
  return /^[1-9]\d*$/.test(String(id)) && Number.isSafeInteger(Number(id))
    ? Number(id)
    : null
}

export { clearAuthSession, hasActiveSession } from '../utils/session.js'

/**
 * 校验咨询登录后的回跳地址与路由。
 * @param {object} router 当前 Vue Router。
 * @param {*} target 候选回跳地址。
 * @returns {string|null} 无效或非预期咨询锚点时返回空值。
 */
export function resolveInquiryReturn(router, target) {
  if (typeof target !== 'string') return null

  const match = /^\/(contact|(?:(tour|destination)\/([1-9]\d*)))#inquiry$/.exec(target)
  if (!match || match[0] !== target || (match[3] && !inquirySourceId(match[3]))) return null

  const resolved = router.resolve(target)
  const expected = { tour: 'TourDetail', destination: 'DestinationDetail' }[match[2]] || 'Contact'
  if (resolved.name !== expected || resolved.fullPath !== target || resolved.hash !== inquiryHash) {
    return null
  }

  return target
}

/**
 * 校验详情、个人中心等允许回跳的站内地址。
 * @param {object} router 当前 Vue Router。
 * @param {*} target 候选回跳地址。
 * @returns {string|null} 路由或参数不符合约定时返回空值。
 */
export function resolveSafeReturn(router, target) {
  if (typeof target !== 'string') return null

  const inquiryTarget = resolveInquiryReturn(router, target)
  if (inquiryTarget) return inquiryTarget

  // 允许受限的站内回跳路径：线路详情（含 #booking）、目的地详情、个人中心（含允许的 tab）
  const detailMatch = /^\/(tour|destination)\/([1-9]\d*)(#booking)?$/.exec(target)
  if (detailMatch && detailMatch[0] === target && inquirySourceId(detailMatch[2])) {
    const resolved = router.resolve(target)
    const expected = detailMatch[1] === 'tour' ? 'TourDetail' : 'DestinationDetail'
    if (resolved.name === expected && resolved.fullPath === target) {
      return target
    }
    return null
  }

  const profileMatch = /^\/profile(?:\?tab=(orders|inquiries|favorites|profile))?$/.exec(target)
  if (profileMatch && profileMatch[0] === target) {
    const resolved = router.resolve(target)
    if (resolved.name === 'Profile' && resolved.fullPath === target) {
      return target
    }
    return null
  }

  return null
}

/**
 * 生成咨询操作需要的登录路由。
 * @param {object} router 当前 Vue Router。
 * @param {object} route 当前页面路由。
 * @returns {object} 无有效回跳目标时只前往登录页。
 */
export function inquiryLogin(router, route) {
  const target = route.name === 'Contact' && route.fullPath === '/contact'
    ? '/contact' + inquiryHash
    : route.fullPath
  const redirect = resolveSafeReturn(router, target)
  return redirect ? { name: 'Login', query: { redirect } } : { name: 'Login' }
}
