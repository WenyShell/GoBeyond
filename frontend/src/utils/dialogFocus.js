/**
 * Tab 到达抽屉边缘时回到另一端，键盘不会进入遮罩下的页面。
 * @param {KeyboardEvent} event 绑定在抽屉容器上的 Tab 事件。
 * @returns {void} 没有可聚焦项时保持浏览器默认行为。
 */
export function keepDialogFocus(event) {
  const controls = Array.from(event.currentTarget.querySelectorAll(
    'button:not([disabled]), a[href], input:not([disabled]), [tabindex="0"]'
  )).filter(element => element.getClientRects().length)
  const first = controls[0]
  const last = controls.at(-1)
  if (!first || event.target !== (event.shiftKey ? first : last)) return
  event.preventDefault()
  const next = event.shiftKey ? last : first
  next.focus()
}
