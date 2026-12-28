import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'
import {
  authErrorMessage,
  isRateLimited,
  isRejectedOutcome,
  requestErrorMessage,
  requestErrorStatus
} from '../src/utils/requestError.js'
import { accountStorage, clearAuthSession, hasActiveSession, setAuthSession } from '../src/utils/session.js'

const read = rel => readFile(new URL(rel, import.meta.url), 'utf8')

test('unifies user-facing error copy for 429, auth failures, server failures and network errors', () => {
  assert.equal(requestErrorMessage({ response: { status: 429 } }), '操作太频繁，请稍等再试')
  assert.equal(requestErrorMessage({ response: { status: 401 } }), '登录已过期，请重新登录')
  assert.equal(requestErrorMessage({ response: { status: 503 } }), '服务器繁忙，请稍后重试')
  assert.equal(requestErrorMessage({ code: 'ECONNABORTED' }), '请求超时，请重试')
  assert.equal(requestErrorMessage({}, '表单兜底'), '表单兜底')
  assert.equal(requestErrorMessage({ response: { status: 429, data: { message: 'Redis 限流: key=login:127.0.0.1' } } }), '操作太频繁，请稍等再试')
  assert.equal(requestErrorMessage({ response: { status: 500, data: { message: 'SQL syntax error near ...' } } }), '服务器繁忙，请稍后重试')

  assert.equal(isRateLimited({ response: { status: 429 } }), true)
  assert.equal(isRateLimited({ response: { data: { code: 429 } }, code: 429 }), true)
  assert.equal(isRateLimited({ response: { status: 401 } }), false)

  assert.equal(requestErrorStatus({ response: { status: 200, data: { code: 429 } } }), 429)
  assert.equal(requestErrorStatus({ status: 403 }), 403)
  assert.equal(requestErrorStatus({}), null)

  assert.equal(isRejectedOutcome({ response: { status: 409, data: { data: { outcome: 'rejected' } } } }), true)
  assert.equal(isRejectedOutcome({ response: { status: 500, data: { data: { outcome: 'rejected' } } } }), false)
})

test('auth forms keep validation messages but never leak rate-limit or server internals', () => {
  assert.equal(authErrorMessage({ response: { status: 400, data: { message: '验证码错误' } } }, '登录失败'), '验证码错误')
  assert.equal(authErrorMessage({ response: { status: 429, data: { message: '登录过于频繁' } } }, '登录失败'), '操作太频繁，请稍等再试')
  assert.equal(authErrorMessage({ status: 500, response: { status: 500, data: { message: 'NPE' } } }, '登录失败'), '服务器繁忙，请稍后重试')
  // 登录失败（401）无业务提示时用表单兜底，不显示“登录已过期”。
  assert.equal(authErrorMessage({ response: { status: 401, data: {} } }, '登录失败，请检查用户名和密码'), '登录失败，请检查用户名和密码')
  assert.equal(authErrorMessage({ code: 'ERR_NETWORK' }, '注册失败，请检查信息'), '注册失败，请检查信息')
  assert.equal(authErrorMessage({ response: { status: 401, data: { message: '用户名或密码错误' } } }, '登录失败'), '用户名或密码错误')
})

test('session helper stores role and clears credentials including rate-limited login state', () => {
  setAuthSession({ token: 't-1', username: 'alice', role: 1 })
  assert.equal(hasActiveSession(), true)
  assert.equal(accountStorage.getItem('token'), 't-1')
  assert.equal(accountStorage.getItem('role'), '1')
  assert.equal(accountStorage.getItem('username'), 'alice')
  clearAuthSession()
  assert.equal(hasActiveSession(), false)
  assert.equal(accountStorage.getItem('token'), null)
  assert.equal(accountStorage.getItem('role'), null)
  assert.equal(accountStorage.getItem('isLoggedIn'), null)
})

test('login endpoints stay anonymous/silent and only protected 401 clears the session', async () => {
  const request = await read('../src/api/request.js')
  const api = await read('../src/api/index.js')
  assert.match(request, /config\.anonymous \? null/)
  assert.match(request, /status === 401 && config\?\.protectedRequest/)
  assert.match(request, /config\.sentToken === accountStorage\.getItem\('token'\)/)
  assert.match(request, /if \(!config\?\.silent\) Message\.error\(error\.message\)/)
  assert.match(api, /login: \(data\) => \{\s*return request\.post\('\/users\/login', data, \{ anonymous: true, silent: true \}\)/)
  assert.match(api, /getCaptcha: \(config = \{\}\) => \{\s*return request\.get\('\/users\/captcha', \{ params: \{ t: Date\.now\(\) \}, anonymous: true, silent: true, \.\.\.config \}\)/)
  assert.match(api, /register: \(data\) => \{\s*return request\.post\('\/users\/register', data, \{ anonymous: true, silent: true \}\)/)
  assert.match(api, /getUserInfo: \(config = \{\}\) => \{\s*return request\.get\('\/users\/profile', \{ \.\.\.config, protectedRequest: true \}\)/)
})

test('four favorite pages share one pressed-state, touch target and focus style', async () => {
  const files = [
    '../src/views/Destinations.vue',
    '../src/views/Tours.vue',
    '../src/views/DestinationDetail.vue',
    '../src/views/TourDetail.vue'
  ]
  for (const file of files) {
    const source = await read(file)
    assert.match(source, /:aria-pressed=/, `${file} needs aria-pressed`)
    assert.match(source, /fav-card-btn|fav-hero-btn/, `${file} needs favorite button class`)
    assert.match(source, /(?:min-height: 44px|height: 44px)/, `${file} favorite control needs 44px touch target`)
    assert.match(source, /:focus-visible/, `${file} favorite control needs focus-visible`)
    assert.doesNotMatch(source, /:color="is(?:Dest|Tour)Fav(?:orited)? \? '#(?:ef4444|f59e0b)'/, `${file} must not hardcode heart colors`)
    assert.match(source, /if \((?:dest|tour|destination\.value|tour\.value)\?\.id == null\) return/, `${file} guards missing id`)
  }
})

test('rate-limited auth submits keep the current captcha and show fixed copy', async () => {
  const [login, register, forgot] = await Promise.all([
    read('../src/views/Login.vue'),
    read('../src/views/Register.vue'),
    read('../src/views/ForgotPassword.vue')
  ])
  assert.match(login, /isRateLimited/)
  assert.match(login, /if \(!isRateLimited\(error\)\) await refreshCaptcha\(\)/)
  assert.match(register, /if \(!isRateLimited\(error\)\)/)
  assert.match(login, /authErrorMessage\(error, '登录失败，请检查用户名和密码'\)/)
  assert.match(register, /authErrorMessage\(error, '注册失败，请检查信息'\)/)
  assert.match(forgot, /requestErrorMessage\(error, '发送失败，请重试'\)/)
  assert.match(forgot, /requestErrorMessage\(error, '重置失败，请重试'\)/)
})

test('AI config view is gated by admin role and drops back to chat on role loss', async () => {
  const source = await read('../src/components/AiAssistant.vue')
  assert.match(source, /const isAdmin = computed\(\(\) => \{[\s\S]*?String\(accountStorage\.getItem\('role'\) \?\? ''\) === '1'/)
  assert.match(source, /<button\s+v-if="isAdmin"[\s\S]*?toggleConfigView/)
  assert.match(source, /<div v-else-if="isAdmin" class="config-scroll">/)
  assert.match(source, /watch\(isAdmin, admin => \{\s*if \(!admin && activeView\.value === 'config'\) activeView\.value = 'chat'\s*\}\)/)
  assert.match(source, /const toggleConfigView = \(\) => \{\s*if \(!isAdmin\.value\) return/)
})

test('confirm dialog replaces native confirm with a resettled MessageBox and accessible markup', async () => {
  const [message, profile] = await Promise.all([read('../src/utils/message.js'), read('../src/views/Profile.vue')])
  assert.doesNotMatch(profile, /window\.confirm/)
  assert.match(profile, /MessageBox\.confirm\(/)
  assert.match(message, /role: 'alertdialog'/)
  assert.match(message, /'aria-modal': 'true'/)
  assert.match(message, /event\.key === 'Escape'/)
  assert.match(message, /done\?\.\(confirmed\)/)
  assert.match(message, /if \(event\.target === event\.currentTarget\) this\.cancel\(\)/)
  assert.match(message, /if \(this\.settled\) return/)
  assert.doesNotMatch(message, /window\.confirm/)
})

test('hero walkthrough fixes cover counter padding, slide bounds, touch targets and reduced motion', async () => {
  const home = await read('../src/views/Home.vue')
  assert.match(home, /padStart\(2, '0'\)/)
  assert.match(home, /if \(currentSlide\.value >= carouselItems\.value\.length\) currentSlide\.value = 0/)
  assert.match(home, /\.hero-ctrl-btn \{[^}]*width: 44px;[^}]*height: 44px;/s)
  assert.match(home, /\.hero-search-btn \{[^}]*min-height: 44px;/s)
  assert.match(home, /@media \(prefers-reduced-motion: reduce\)/)
  assert.match(home, /aria-roledescription="carousel"/)
})
