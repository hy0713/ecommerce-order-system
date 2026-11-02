import { createClient } from './request'

// 经网关鉴权；游客聊天收到 401 时提示登录，保留当前页面。
const client = createClient({
  baseURL: 'http://localhost:8080/api/agent',
  timeout: 120000,
  redirectOnUnauthorized: false,
  networkMessage: '智能客服不可用，请确认后端服务已启动'
})

// 保留 Agent 原有的 get/delete 第二参数为 query 的调用约定。
export default {
  get: (url, params) => client.get(url, null, params),
  post: client.post,
  delete: (url, params) => client.delete(url, null, params)
}
