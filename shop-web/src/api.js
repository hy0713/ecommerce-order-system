export async function api(path, method = 'GET', body) {
  const headers = {}
  const token = sessionStorage.shopToken
  if (token) headers.Authorization = 'Bearer ' + token
  if (body && !(body instanceof FormData)) {
    headers['Content-Type'] = 'application/json'
    body = JSON.stringify(body)
  }
  const res = await fetch('/api/' + path, {
    method,
    headers,
    body,
    signal: AbortSignal.timeout(path.startsWith('agent/') ? 120000 : 15000),
  })
  const result = await res.json().catch(() => null)
  if (res.status === 401 || result?.code === 401) {
    sessionStorage.removeItem('shopToken')
    throw Error('登录已失效，请重新登录')
  }
  if (!res.ok || result?.code !== 200)
    throw Error(result?.message || '服务暂不可用，请检查网关和对应服务')
  return result.data
}
export function flatten(tree, depth = 0) {
  return tree.flatMap((c) => [
    { ...c, label: '　'.repeat(depth) + c.name },
    ...flatten(c.children || [], depth + 1),
  ])
}
export const money = (n) => '¥' + Number(n).toFixed(2)
export const statuses = ['待支付', '待发货', '已发货', '已完成', '已取消']
