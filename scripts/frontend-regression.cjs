const test = require('node:test')
const assert = require('node:assert/strict')
const { readFileSync } = require('node:fs')
const { resolve } = require('node:path')
function source(file) {
  const code = readFileSync(resolve(__dirname, '..', file))
  return import('data:text/javascript;base64,' + code.toString('base64'))
}
const commerce = source('ecommerce-mini-program/src/commerce.js')
const web = source('shop-web/src/api.js')
const id = '990000000000000001'
const item = { id, productId: '990000000000000002', quantity: 3, selected: 1, productPrice: 0.1 }
test('只汇总已选择商品，按分计算', async () => {
  const { selected, total } = await commerce
  assert.equal(total(selected([item, { ...item, selected: 0 }])), '¥0.30')
})
test('购物车下单不带直购字段，雪花编号保持字符串', async () => {
  const { orderBody } = await commerce
  assert.deepEqual(orderBody(id, 'retry'), { addressId: id, requestId: 'retry' })
  assert.deepEqual(orderBody(id, 'buy', item.productId, 2), {
    addressId: id,
    requestId: 'buy',
    buyNowProductId: item.productId,
    buyNowQuantity: 2,
  })
})
test('重试复用请求号，购物车顺序不影响结果', async () => {
  const { checkoutKey, checkoutAttempt } = await commerce
  const second = { ...item, id: '2' }
  const key = checkoutKey('u', id, [item, second])
  const attempt = checkoutAttempt(key)
  assert.equal(
    checkoutAttempt(checkoutKey('u', id, [second, item]), attempt).requestId,
    attempt.requestId,
  )
})
test('用户、地址、数量、金额、购买方式变化都重新结算', async () => {
  const { checkoutKey, checkoutAttempt } = await commerce
  const key = checkoutKey('u', id, [item])
  for (const changed of [
    checkoutKey('v', id, [item]),
    checkoutKey('u', '2', [item]),
    checkoutKey('u', id, [{ ...item, quantity: 4 }]),
    checkoutKey('u', id, [{ ...item, productPrice: 3 }]),
    checkoutKey('u', id, [item], item.productId),
  ]) {
    assert.notEqual(checkoutAttempt(changed, { key, requestId: 'previous' }).requestId, 'previous')
  }
})
test('两端状态顺序与后端 0 到 4 一致', async () => {
  const expected = ['待支付', '待发货', '已发货', '已完成', '已取消']
  assert.deepEqual((await commerce).states, expected)
  assert.deepEqual((await web).statuses, expected)
})
test('分类树保留父子顺序', async () => {
  const { flatten } = await web
  assert.deepEqual(
    flatten([{ name: '食品', children: [{ name: '水果' }] }]).map((i) => i.label),
    ['食品', '　水果'],
  )
})
test('网关请求附带凭证，401 清除登录', async (t) => {
  const { api } = await web
  global.sessionStorage = {
    shopToken: 'test',
    removeItem(k) {
      delete this[k]
    },
  }
  t.after(() => delete global.sessionStorage)
  t.mock.method(global, 'fetch', async (url, options) => {
    assert.equal(url, '/api/order/' + id + '/ship')
    assert.equal(options.headers.Authorization, 'Bearer test')
    assert.equal(options.method, 'POST')
    return Response.json({ code: 401 })
  })
  await assert.rejects(api('order/' + id + '/ship', 'POST'), /登录/)
  assert.equal(sessionStorage.shopToken, undefined)
})
