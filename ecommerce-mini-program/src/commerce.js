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
