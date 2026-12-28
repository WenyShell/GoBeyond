import { computed, ref } from 'vue'
import { DESTINATION_GUIDES } from '../data/destinationGuides.js'
import { extractDays, parseStringList, resolveTourCounts } from './normalize.js'
import { resolveImageUrl } from './media.js'

export const compareLimit = 3
const tours = ref([])
const drawerOpen = ref(false)
export const compareTours = computed(() => tours.value)
export const compareDrawerOpen = computed(() => drawerOpen.value)

const sameTour = (tour, id) => String(tour.id) === String(id)
const numberOrNull = value => value != null && value !== '' && Number.isFinite(Number(value)) ? Number(value) : null

/**
 * 判断该线路是否已选用于对比。
 * @param {string|number} id 线路 ID。
 * @returns {boolean} 无选择时为 false。
 */
export function isCompared(id) {
  return tours.value.some(tour => sameTour(tour, id))
}

/**
 * 加入或移除对比，列表最多三条，接口缺失时仍保留卡片快照。
 * @param {object} tour 当前线路摘要。
 * @returns {'added'|'removed'|'limit'|'invalid'} 操作结果。
 */
export function toggleCompare(tour) {
  if (tour?.id == null) return 'invalid'
  if (isCompared(tour.id)) {
    removeCompared(tour.id)
    return 'removed'
  }
  if (tours.value.length >= compareLimit) return 'limit'
  tours.value = [...tours.value, { ...tour, title: tour.title || tour.name, image: resolveImageUrl(tour.image || tour.coverImage) }]
  return 'added'
}

/**
 * 移除指定线路，最后一条移除时关闭抽屉。
 * @param {string|number} id 线路 ID。
 * @returns {void}
 */
export function removeCompared(id) {
  tours.value = tours.value.filter(tour => !sameTour(tour, id))
  if (!tours.value.length) drawerOpen.value = false
}

/**
 * 清空本次对比并关闭抽屉。
 * @returns {void}
 */
export function clearCompare() {
  tours.value = []
  drawerOpen.value = false
}

/**
 * 切换对比抽屉，无线路时保持关闭。
 * @param {boolean} open 是否打开。
 * @returns {void}
 */
export function setCompareDrawer(open) {
  drawerOpen.value = open && tours.value.length > 0
}

/**
 * 生成助理提示词，提供选中线路名称及 ID 以便准确查询。
 * @param {Array} [selected] 当前选择。
 * @returns {string} 无选择时返回空文本。
 */
export function comparePrompt(selected = tours.value) {
  if (!selected.length) return ''
  const names = selected.map(tour => `「${tour.title}」（ID ${tour.id}）`).join('、')
  return `请帮我比较${names}。先问问我和谁同行，再按同行人的需求权衡行程节奏、玩法和费用。`
}

function groupSize(tour) {
  if (tour.minGroupSize != null && tour.maxGroupSize != null) return `${tour.minGroupSize}–${tour.maxGroupSize} 人`
  const size = tour.groupSize ?? tour.group_size ?? tour.maxGroupSize
  return size == null || size === '' ? '' : /人|团/.test(size) ? String(size) : `${size} 人`
}

function bestMonths(tour) {
  const target = tour.destinationName || tour.destination?.name || tour.destination || tour.title || ''
  const guide = DESTINATION_GUIDES.find(entry => entry.matchKeywords.some(word => String(target).includes(word)))
  return guide?.bestMonths?.map(month => `${month}月`).join('、') || ''
}

function numberField(tour, keys) {
  return numberOrNull(keys.map(key => tour[key]).find(value => value != null))
}

function nights(tour, days) {
  const value = tour.nights ?? tour.durationNights ?? String(tour.duration ?? '').match(/(\d+)\s*晚/)?.[1]
  return numberOrNull(value) ?? (days ? days - 1 : null)
}

const money = value => value == null ? '' : `¥${value.toLocaleString('zh-CN')}`
const display = (value, unit) => value == null ? '' : `${value} ${unit}`

/**
 * 生成对比表的显示值和优选标记，缺少详情时使用列表快照，未知字段留空。
 * @param {Array<object>} selected 已和按需加载的详情合并的线路。
 * @param {boolean} [differentOnly=false] 是否隐藏值完全相同的行。
 * @returns {Array<{key:string,label:string,values:Array<string>,best:Array<boolean>}>} 比较行。
 */
export function buildCompareRows(selected, differentOnly = false) {
  const price = tour => numberField(tour, ['price', 'adultPrice', 'minPrice'])
  const rating = tour => numberField(tour, ['rating', 'score'])
  const fields = [
    ['price', '参考价', tour => money(price(tour)), price, Math.min],
    ['childPrice', '儿童价', tour => money(numberField(tour, ['childPrice', 'child_price']))],
    ['duration', '天数 / 晚数', tour => {
      const days = extractDays(tour)
      return days ? `${days} 天 / ${nights(tour, days)} 晚` : tour.duration || tour.meta || ''
    }],
    ['group', '小团人数', groupSize],
    ['rating', '评分', tour => display(rating(tour), '分'), rating, Math.max],
    ['bookings', '预订人数', tour => resolveTourCounts(tour).hasBookings ? display(resolveTourCounts(tour).bookingCount, '人') : ''],
    ['months', '最佳月份', bestMonths],
    ['activities', '核心玩法', tour => parseStringList(tour.coreActivities ?? tour.travelStyles ?? tour.tags).join('、')],
    ['highlights', '亮点', tour => parseStringList(tour.highlights).join('、')],
    ['includes', '费用包含', tour => parseStringList(tour.includes ?? tour.costIncludes ?? tour.cost_includes ?? tour.priceIncludes).join('、')]
  ]
  return fields.map(([key, label, format, getNumber, choose]) => {
    const values = selected.map(format)
    const numbers = getNumber ? selected.map(getNumber) : []
    const known = [...new Set(numbers.filter(value => value != null && value > 0))]
    // 至少有两个不同的有效报价或评分，再强调其中一项。
    const bestValue = known.length > 1 ? choose(...known) : null
    return { key, label, values, best: numbers.map(value => bestValue != null && value === bestValue) }
  }).filter(row => !differentOnly || selected.length <= 1 || new Set(row.values).size > 1)
}
