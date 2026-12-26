export function normalizePhone(value) {
  return String(value ?? '')
    .replace(/[０-９＋－]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0xfee0))
    .replace(/[\s-]/g, '')
    .replace(/^\+86/, '')
}

// 每行只允许一个写请求在途，期间的点击直接更新目标数量。
export async function adjustQuantity(item, delta, save) {
  const limit = Math.min(999, item.stock)
  if (item.productStatus !== 1 || limit < 1) return
  const next = Math.min(limit, Math.max(1, item.quantity + delta))
  if (next === item.quantity) return
  let confirmed = item.quantity
  item.quantity = next
  if (item.saving) return
  item.saving = true
  try {
    while (confirmed !== item.quantity) {
      const target = item.quantity
      await save(target)
      confirmed = target
      item.invalid = false
    }
  } catch (err) {
    item.quantity = confirmed
    throw err
  } finally {
    item.saving = false
  }
}

export const money = (value) => '¥' + Number(value).toFixed(2)
export const total = (items) =>
  money(items.reduce((sum, i) => sum + Math.round(i.productPrice * 100) * i.quantity, 0) / 100)
export const selected = (items) => items.filter((i) => Number(i.selected) === 1)
export const states = ['待支付', '待发货', '已发货', '已完成', '已取消']
export const steps = [
  '请核对金额后模拟付款，也可以取消订单。',
  '已付款，等待商家发货。',
  '商家已发货，签收后由商家完成订单。',
  '交易已完成。',
  '订单已取消，无需付款。',
]
export function checkoutKey(user, address, items, direct) {
  return JSON.stringify([
    user,
    address,
    direct,
    items.map((i) => [i.id, i.productId, i.quantity, i.productPrice]).sort(),
  ])
}
export function checkoutAttempt(key, pending) {
  if (pending?.key === key) return pending
  return { key, requestId: Date.now() + '_' + Math.random().toString(36).slice(2) }
}
export function orderBody(addressId, requestId, direct, quantity) {
  const body = { addressId, requestId }
  if (direct) {
    body.buyNowProductId = direct
    body.buyNowQuantity = quantity
  }
  return body
}
