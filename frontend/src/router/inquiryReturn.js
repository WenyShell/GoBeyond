export const inquiryHash = '#inquiry'
export const bookingHash = '#booking'

export function inquirySourceId(id) {
  return /^[1-9]\d*$/.test(String(id)) && Number.isSafeInteger(Number(id))
    ? Number(id)
    : null
}

export function clearAuthSession() {
  localStorage.removeItem('token')
  localStorage.removeItem('isLoggedIn')
  localStorage.removeItem('username')
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new Event('auth-changed'))
  }
}

export function hasActiveSession() {
  return localStorage.getItem('isLoggedIn') === 'true' && Boolean(localStorage.getItem('token'))
}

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

export function inquiryLogin(router, route) {
  const target = route.name === 'Contact' && route.fullPath === '/contact'
    ? '/contact' + inquiryHash
    : route.fullPath
  const redirect = resolveSafeReturn(router, target)
  return redirect ? { name: 'Login', query: { redirect } } : { name: 'Login' }
}
