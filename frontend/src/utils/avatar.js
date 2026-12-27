export const avatarFileTypes = 'image/png,image/jpeg,image/webp,image/gif'
export const maxAvatarBytes = 2 * 1024 * 1024

export function validateAvatarFile(file) {
  if (!avatarFileTypes.split(',').includes(file.type)) {
    return '请选择 PNG、JPG、WebP 或 GIF 图片。'
  }
  if (!file.size) return '这张图片是空文件，请换一张。'
  if (file.size > maxAvatarBytes) return '图片不能超过 2 MB，请换一张小一点的。'
  return ''
}

export function fitAvatarSize(width, height) {
  const scale = Math.min(1, 400 / Math.max(width, height))
  return {
    width: Math.max(1, Math.round(width * scale)),
    height: Math.max(1, Math.round(height * scale))
  }
}

export async function readAvatarFile(file) {
  const original = await new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => resolve(reader.result)
    reader.onerror = reject
    reader.onabort = reject
    reader.readAsDataURL(file)
  })
  if (file.type === 'image/gif') return original

  try {
    const image = new Image()
    image.src = original
    await image.decode()
    const size = fitAvatarSize(image.naturalWidth, image.naturalHeight)
    const canvas = document.createElement('canvas')
    canvas.width = size.width
    canvas.height = size.height
    canvas.getContext('2d').drawImage(image, 0, 0, size.width, size.height)
    const compressed = canvas.toDataURL('image/webp', 0.85)
    const resized = size.width !== image.naturalWidth || size.height !== image.naturalHeight
    if (compressed !== 'data:,' && (resized || compressed.length < original.length)) {
      return compressed
    }
  } catch {
    // 旧浏览器、图片解码或 canvas 出错时仍可使用原图。
  }
  return original
}

const avatarCacheKey = 'gobeyond.profile-avatar'
let unsavedCache

export function readCachedAvatar(username) {
  try {
    const entry = unsavedCache ?? JSON.parse(localStorage.getItem(avatarCacheKey))
    return entry?.username === username && typeof entry.avatar === 'string' ? entry.avatar : ''
  } catch {
    return ''
  }
}

export function syncProfileAvatar(username, avatar) {
  if (!username || username !== localStorage.getItem('username')) return
  const entry = { username, avatar }
  try {
    localStorage.setItem(avatarCacheKey, JSON.stringify(entry))
    unsavedCache = undefined
  } catch {
    // 存储已满时，本页顶栏仍可立即更新。
    unsavedCache = entry
  }
  window.dispatchEvent(new Event('auth-changed'))
}
