import { resolveImageUrl } from './media.js'
import { isTravelAccount, notifyTravelChange, readJson, travelAccount, writeStored } from './travelStorage.js'

const prefix = 'gobeyond:favorites:'
const guestKey = prefix + 'guest'
const importBatchSize = 100
const jobs = new Map()
let remote
const empty = () => ({ tours: [], destinations: [] })
const bucketFor = type => /^(destination|destinations)$/i.test(type) ? 'destinations' : 'tours'
const accountKey = account => 'gobeyond:favorites-account:' + account.username
const typeFor = bucket => bucket === 'destinations' ? 'destination' : 'tour'
const sameId = (item, id) => String(item.id) === String(id)
const operationId = ({ targetType, targetId }) => targetType + ':' + targetId

function read(key, storage) {
  const data = readJson(key, {}, storage)
  return {
    ...data,
    tours: Array.isArray(data.tours) ? data.tours.filter(item => item?.id != null) : [],
    destinations: Array.isArray(data.destinations) ? data.destinations.filter(item => item?.id != null) : [],
    imports: Array.isArray(data.imports) ? data.imports : [],
    pending: data.pending && typeof data.pending === 'object' ? data.pending : {}
  }
}

function write(key, data, storage, notify = true) {
  writeStored(key, JSON.stringify(data), storage)
  if (notify) notifyTravelChange('favorites-changed')
}

function snapshot(bucket, item) {
  return {
    id: item.id,
    title: item.title || item.name || '精选推荐',
    image: resolveImageUrl(item.image || item.coverImage),
    price: Number(item.price) || 0,
    rating: Number(item.rating) || 4.8,
    meta: item.meta || (bucket === 'tours' ? item.duration || '多日游' : item.location || item.bestTime || ''),
    savedAt: item.savedAt || item.createdAt || new Date().toISOString()
  }
}

/**
 * 返回当前收藏缓存键，游客与每个账号的数据各自保存。
 * @param {Storage} [storage] 可选存储。
 * @returns {string} 当前会话的存储键。
 */
export function getFavoriteStorageKey(storage) {
  const account = travelAccount(storage)
  return account ? accountKey(account) : guestKey
}

/**
 * 读取当前收藏，兼容旧版本按用户名保存的记录。
 * @param {Storage} [storage] 可选存储。
 * @returns {{tours:Array,destinations:Array}} 缺失时返回两个空列表。
 */
export function getFavorites(storage) {
  const account = travelAccount(storage)
  const data = read(getFavoriteStorageKey(storage), storage)
  const visible = account && !data.initialized && account.username !== 'guest'
    ? read(prefix + account.username, storage) : data
  return { tours: visible.tours, destinations: visible.destinations }
}

/**
 * 检查当前心愿单是否含指定目标。
 * @param {string} type 线路或目的地类别。
 * @param {number|string} id 目标 ID。
 * @param {Storage} [storage] 可选存储。
 * @returns {boolean} 缓存内没有记录时为 false。
 */
export function isFavorite(type, id, storage) {
  return getFavorites(storage)[bucketFor(type)].some(item => sameId(item, id))
}

function setVisible(data, bucket, item, favorite) {
  const list = data[bucket]
  if (favorite && !list.some(entry => sameId(entry, item.id))) list.unshift(item)
  if (!favorite) data[bucket] = list.filter(entry => !sameId(entry, item.id))
}

function claimLocal(account, storage) {
  const key = accountKey(account)
  const record = read(key, storage)
  const sources = [read(guestKey, storage)]
  if (!record.initialized && account.username !== 'guest') sources.push(read(prefix + account.username, storage))
  for (const source of sources) {
    for (const bucket of Object.keys(empty())) {
      for (const item of source[bucket]) {
        const operation = { targetType: typeFor(bucket), targetId: item.id }
        if (record.pending[operationId(operation)]?.desired === false) continue
        setVisible(record, bucket, item, true)
        if (!record.imports.some(entry => operationId(entry) === operationId(operation))) record.imports.push(operation)
      }
    }
  }
  const hasGuest = sources[0].tours.length || sources[0].destinations.length
  if (hasGuest || !record.initialized) {
    // 先把原记录交给当前账号，再清空游客键；远端失败也由该账号重试。
    record.initialized = true
    write(key, record, storage, false)
    if (hasGuest) write(guestKey, empty(), storage, false)
    notifyTravelChange('favorites-changed')
  }
  return record
}

function updateFavorite(type, item, desired, storage) {
  const bucket = bucketFor(type)
  const account = travelAccount(storage)
  const key = getFavoriteStorageKey(storage)
  const record = account ? claimLocal(account, storage) : read(key, storage)
  const saved = snapshot(bucket, item)
  setVisible(record, bucket, saved, desired)
  if (account) {
    const operation = { targetType: typeFor(bucket), targetId: item.id, desired, item: saved, revision: `${Date.now()}-${Math.random()}` }
    const id = operationId(operation)
    if (!desired) record.imports = record.imports.filter(entry => operationId(entry) !== id)
    record.pending[id] = operation
  }
  write(key, record, storage)
  if (account) void syncFavoriteAccount(remote, storage)
}

/**
 * 切换收藏并立即更新本地界面，登录时排队写入服务端。
 * @param {string} type 线路或目的地类别。
 * @param {object} item 目标和用于离线展示的摘要。
 * @param {Storage} [storage] 可选存储。
 * @returns {boolean} 切换后的状态，无目标时为 false。
 */
export function toggleFavorite(type, item, storage) {
  if (item?.id == null) return false
  const desired = !isFavorite(type, item.id, storage)
  updateFavorite(type, item, desired, storage)
  return desired
}

/**
 * 移除收藏并返回最新列表，服务端暂不可用时保留移除操作。
 * @param {string} type 线路或目的地类别。
 * @param {number|string} id 目标 ID。
 * @param {Storage} [storage] 可选存储。
 * @returns {{tours:Array,destinations:Array}} 当前收藏。
 */
export function removeFavorite(type, id, storage) {
  const item = getFavorites(storage)[bucketFor(type)].find(entry => sameId(entry, id))
  if (item) updateFavorite(type, item, false, storage)
  return getFavorites(storage)
}

/**
 * 计算线路与目的地的收藏总数。
 * @param {Storage} [storage] 可选存储。
 * @returns {number} 缺失时为零。
 */
export function getFavoritesCount(storage) {
  const { tours, destinations } = getFavorites(storage)
  return tours.length + destinations.length
}

function normalizeRemote(data, local) {
  const result = empty()
  const grouped = Array.isArray(data?.tours) || Array.isArray(data?.destinations)
  const rows = [data, data?.items, data?.favorites, data?.records, data?.list, data?.content].find(Array.isArray)
  if (!grouped && !rows) throw new TypeError('无法读取收藏列表')
  const add = (row, type) => {
    if (!row || !/^(tours?|destinations?)$/i.test(type || '')) return
    const bucket = bucketFor(type)
    const target = row.target ?? row.tour ?? row.destination ?? {}
    const id = row.targetId ?? target.id ?? row.id
    if (id == null) return
    const cached = local[bucket].find(item => sameId(item, id))
    if (result[bucket].some(item => sameId(item, id))) return
    result[bucket].push(snapshot(bucket, {
      ...cached, ...row, ...target, id,
      title: target.title ?? target.name ?? row.title ?? row.targetTitle ?? row.targetName ?? row.name ?? cached?.title,
      image: target.image ?? target.coverImage ?? row.image ?? row.targetImage ?? cached?.image,
      savedAt: row.savedAt || row.createTime || cached?.savedAt
    }))
  }
  if (grouped) {
    for (const bucket of Object.keys(result)) for (const row of data[bucket] || []) add(row, bucket)
  } else {
    for (const row of rows) add(row, row?.targetType ?? row?.type)
  }
  return result
}

/**
 * 合并游客和旧版收藏，拉取账号列表并重放本地未完成的操作。
 * @param {{getFavorites:Function,toggleFavoriteApi:Function,syncFavoritesApi:Function}} [client] 接口实现。
 * @param {Storage} [storage] 可选存储。
 * @returns {Promise<boolean>} 缺接口或失败时返回 false，保留待同步数据。
 */
export function syncFavoriteAccount(client = remote, storage) {
  remote = client
  const account = travelAccount(storage)
  if (!client || !account) return Promise.resolve(false)
  const key = accountKey(account)
  if (jobs.has(key)) return jobs.get(key)
  claimLocal(account, storage)

  const sync = async () => {
    try {
      const local = read(key, storage)
      if (!isTravelAccount(account, storage)) return false
      for (let index = 0; index < local.imports.length; index += importBatchSize) {
        await client.syncFavoritesApi(local.imports.slice(index, index + importBatchSize))
        if (!isTravelAccount(account, storage)) return false
      }
      const response = await client.getFavorites()
      if (!isTravelAccount(account, storage)) return false
      const server = normalizeRemote(response, local)
      let latest = read(key, storage)
      latest.imports = latest.imports.filter(item =>
        !local.imports.some(sent => operationId(sent) === operationId(item)) ||
        !server[bucketFor(item.targetType)].some(entry => sameId(entry, item.targetId))
      )
      // toggle 不是幂等的。每次重试先读远端，用期望状态去重，避免请求已成功但响应丢失时反向切换。
      while (Object.keys(latest.pending).length) {
        const [id, operation] = Object.entries(latest.pending)[0]
        const bucket = bucketFor(operation.targetType)
        if (server[bucket].some(item => sameId(item, operation.targetId)) !== operation.desired) {
          const { targetType, targetId } = operation
          const result = await client.toggleFavoriteApi({ targetType, targetId })
          if (!isTravelAccount(account, storage)) return false
          if (typeof result?.favorited === 'boolean' && result.favorited !== operation.desired) return false
          setVisible(server, bucket, operation.item, operation.desired)
        }
        latest = read(key, storage)
        if (latest.pending[id]?.revision === operation.revision) delete latest.pending[id]
        // 同步过程中保留可见缓存和新操作，整轮结束后再替换列表。
        write(key, latest, storage, false)
      }
      // 服务端只接收在售目标。未确认的旧收藏保留原快照，重新上架后仍能合并。
      for (const { targetType, targetId } of latest.imports) {
        const bucket = bucketFor(targetType)
        const item = latest[bucket].find(entry => sameId(entry, targetId))
        if (item) setVisible(server, bucket, item, true)
      }
      write(key, { ...latest, ...server }, storage)
      return true
    } catch {
      return false
    }
  }

  const promise = Promise.resolve().then(sync).then(result => {
    jobs.delete(key)
    const current = travelAccount(storage)
    if (current?.username === account.username && current.token !== account.token) return syncFavoriteAccount(client, storage)
    return result
  })
  jobs.set(key, promise)
  return promise
}
