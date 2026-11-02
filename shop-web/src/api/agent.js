import { createRequest } from './request'

const agentRequest = createRequest({
  baseURL: '/api/agent',
  timeout: 120000,
  redirectOnUnauthorized: false,
  networkMessage: '智能客服服务连接失败，请确认后端已启动'
})

// ===== 会话管理（身份由网关按 token 注入，前端不再传 user_id）=====
export const agentSessionList = () => agentRequest.get('/session/list')
export const agentSessionCreate = (data = {}) => agentRequest.post('/session/create', data)
export const agentSessionDelete = (id) => agentRequest.delete(`/session/delete/${id}`)
export const agentSessionMessages = (id) => agentRequest.get(`/session/${id}/messages`)

// ===== 对话 =====
export const agentChat = (data) => agentRequest.post('/chat', data)

// ===== 知识库 =====
export const agentKnowledgeUpload = (formData) => agentRequest.post('/knowledge/upload', formData)
export const agentKnowledgeList = (params) => agentRequest.get('/knowledge/list', { params })
export const agentKnowledgeDelete = (id) => agentRequest.delete(`/knowledge/delete/${id}`)

// ===== 工具配置 =====
export const agentToolList = () => agentRequest.get('/tool/list')
export const agentToolStatus = (id, status) => agentRequest.put(`/tool/status/${id}`, { status })
