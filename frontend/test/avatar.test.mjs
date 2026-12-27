import assert from 'node:assert/strict'
import test from 'node:test'
import {
  fitAvatarSize,
  maxAvatarBytes,
  readAvatarFile,
  readCachedAvatar,
  syncProfileAvatar,
  validateAvatarFile
} from '../src/utils/avatar.js'

test('avatar accepts only the four image formats and includes the 2 MiB boundary', () => {
  for (const type of ['image/png', 'image/jpeg', 'image/webp', 'image/gif']) {
    assert.equal(validateAvatarFile({ type, size: maxAvatarBytes }), '')
  }
  assert.match(validateAvatarFile({ type: 'image/png', size: maxAvatarBytes + 1 }), /2 MB/)
  assert.match(validateAvatarFile({ type: 'image/svg+xml', size: 50 }), /PNG/)
  assert.match(validateAvatarFile({ type: 'image/png', size: 0 }), /空文件/)
})

test('avatar dimensions fit 400 × 400 without stretching or enlarging', () => {
  assert.deepEqual(fitAvatarSize(1000, 500), { width: 400, height: 200 })
  assert.deepEqual(fitAvatarSize(300, 1200), { width: 100, height: 400 })
  assert.deepEqual(fitAvatarSize(1, 3000), { width: 1, height: 400 })
  assert.deepEqual(fitAvatarSize(100, 200), { width: 100, height: 200 })
})

test('avatar preserves GIF data and falls back to the original when canvas fails', async t => {
  const originalReader = globalThis.FileReader
  const originalImage = globalThis.Image
  const originalDocument = globalThis.document
  t.after(() => {
    globalThis.FileReader = originalReader
    globalThis.Image = originalImage
    globalThis.document = originalDocument
  })
  globalThis.FileReader = class {
    readAsDataURL(file) {
      this.result = `data:${file.type};base64,original`
      this.onload()
    }
  }
  let decoded = 0
  globalThis.Image = class {
    async decode() {
      decoded++
      this.naturalWidth = 800
      this.naturalHeight = 400
    }
  }
  globalThis.document = {
    createElement() {
      throw new Error('Canvas unavailable')
    }
  }
  assert.equal(await readAvatarFile({ type: 'image/gif' }), 'data:image/gif;base64,original')
  assert.equal(decoded, 0)
  assert.equal(await readAvatarFile({ type: 'image/png' }), 'data:image/png;base64,original')
  assert.equal(decoded, 1)
})

test('avatar cache stays scoped to the active account and notifies after writing', t => {
  const previousStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage')
  const previousWindow = Object.getOwnPropertyDescriptor(globalThis, 'window')
  t.after(() => {
    if (previousStorage) Object.defineProperty(globalThis, 'localStorage', previousStorage)
    else delete globalThis.localStorage
    if (previousWindow) Object.defineProperty(globalThis, 'window', previousWindow)
    else delete globalThis.window
  })
  const storage = new Map([['username', 'traveler']])
  const events = []
  const localStorage = {
    getItem: key => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, value)
  }
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: localStorage })
  globalThis.window = { dispatchEvent: event => events.push(event.type) }
  syncProfileAvatar('other', 'stale')
  assert.deepEqual(events, [])
  syncProfileAvatar('traveler', 'new-avatar')
  assert.equal(readCachedAvatar('traveler'), 'new-avatar')
  assert.equal(readCachedAvatar('other'), '')
  localStorage.setItem = () => { throw new Error('Storage full') }
  syncProfileAvatar('traveler', 'latest-avatar')
  assert.equal(readCachedAvatar('traveler'), 'latest-avatar')
  assert.deepEqual(events, ['auth-changed', 'auth-changed'])
})
