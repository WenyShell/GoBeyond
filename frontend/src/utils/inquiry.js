import { inquirySourceId } from '../router/inquiryReturn.js'
import { isRejectedOutcome, requestErrorMessage } from './requestError.js'

export const inquiryTypes = {
  product: '旅游产品咨询',
  custom: '行程定制',
  service: '售后服务',
  complaint: '投诉建议',
  other: '其他'
}

/**
 * 计算旧接口兼容的正文长度上限。
 * @param {string} [source] 详情来源。
 * @param {string|number} [sourceId] 详情 ID。
 * @returns {number} 无来源时保留 2000 字符，带来源时预留前缀空间。
 */
export function inquiryContentLimit(source, sourceId) {
  return source ? 2000 - `[source=${source} id=${sourceId}]\n`.length : 2000
}

/**
 * 校验表单并整理提交字段，保留日期原样。
 * @param {object} form 当前咨询表单。
 * @param {string} [source] 详情来源。
 * @param {string|number} [sourceId] 详情 ID。
 * @returns {object} 返回有效提交内容，字段无效时抛出中文错误。
 */
export function createInquiryPayload(form, source, sourceId) {
  if ((source || sourceId != null) && (
    !['tour_detail', 'destination_detail'].includes(source) || !inquirySourceId(sourceId)
  )) {
    throw new Error('咨询来源无效，请从对应详情页进入。')
  }

  const { travelDate, content } = form
  const { name, phone, type, email, destination, budget } = Object.fromEntries(
    ['name', 'phone', 'type', 'email', 'destination', 'budget']
      .map(field => [field, form[field].trim()])
  )
  const peopleCount = form.peopleCount === '' ? 1 : Number(form.peopleCount)

  if (!name || name.length > 50) throw new Error('请输入姓名，最多 50 个字符。')
  const phoneDigits = phone.replace(/\D/g, '').length
  if (phone.length > 20 || !/^\+?[0-9 ()-]+$/.test(phone) || phoneDigits < 7 || phoneDigits > 15) {
    throw new Error('请输入有效的电话号码，包含 7 至 15 位数字，总长最多 20 个字符。')
  }
  if (!Object.prototype.hasOwnProperty.call(inquiryTypes, type)) throw new Error('请选择咨询类型。')
  const contentLimit = inquiryContentLimit(source, sourceId)
  if (!content.trim() || content.length > contentLimit) {
    throw new Error(`请输入咨询内容，正文最多 ${contentLimit} 个字符。`)
  }
  if (email && (email.length > 100 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))) {
    throw new Error('请输入有效的邮箱地址，最多 100 个字符。')
  }
  if (destination.length > 100) throw new Error('目的地最多 100 个字符。')
  if (budget.length > 50) throw new Error('预算最多 50 个字符。')
  if (travelDate) {
    const date = new Date(`${travelDate}T00:00:00Z`)
    if (!/^\d{4}-\d{2}-\d{2}$/.test(travelDate) || !Number.isFinite(date.getTime()) ||
        date.toISOString().slice(0, 10) !== travelDate) {
      throw new Error('请输入有效的出行日期。')
    }
  }
  if (!Number.isInteger(peopleCount) || peopleCount < 1 || peopleCount > 99) {
    throw new Error('出行人数须为 1 至 99 的整数。')
  }

  return {
    name, phone, type, content, peopleCount,
    ...(email && { email }),
    ...(destination && { destination }),
    ...(travelDate && { travelDate }),
    ...(budget && { budget }),
    ...(source && { source, sourceId: inquirySourceId(sourceId) })
  }
}

/**
 * 根据 HTTP 状态和业务结果判断咨询是否已保存。
 * @param {object} response 未解包的 HTTP 响应。
 * @returns {object} 无法确认持久化时返回 pending，供表单保留草稿。
 */
export function getInquiryResult(response) {
  const status = Number(response?.status)
  const result = response?.data
  const code = Number(result?.code)
  const successfulHttp = status >= 200 && status < 300
  const message = typeof result?.message === 'string' ? result.message.trim() : ''
  const errorResponse = { response }

  if (status === 401 || (successfulHttp && code === 401)) {
    return { state: 'unauthorized' }
  }
  if (status === 400 || (successfulHttp && code === 400)) {
    return { state: 'error', message: message || '请检查咨询信息后重新提交。' }
  }
  // 仅 409/422 且明确 outcome=rejected 才表示确定未写入，5xx 一律视为结果不确定并保留草稿。
  if (isRejectedOutcome(errorResponse)) {
    return { state: 'error', message: message || '咨询未写入，可以重新提交。' }
  }
  if (status >= 500 || (successfulHttp && code >= 500)) {
    return { state: 'pending' }
  }
  if (status >= 400 || (successfulHttp && code >= 400)) {
    return { state: 'error', message: requestErrorMessage(errorResponse, '请检查咨询信息后重新提交。') }
  }
  if (successfulHttp && code === 200 && inquirySourceId(result?.data?.id)) {
    const inquiryNo = typeof result.data.inquiryNo === 'string' ? result.data.inquiryNo.trim() : ''
    if (inquiryNo) return { state: 'success', inquiryNo }
  }
  return { state: 'pending' }
}
