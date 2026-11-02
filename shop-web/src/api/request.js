import axios from 'axios'
import { ElMessage } from 'element-plus'
import router from '../router'

// 普通业务与 AI 共用协议处理；AI 可保留游客页面和较长超时。
export function createRequest({
  baseURL = '/api', timeout = 15000, redirectOnUnauthorized = true,
  networkMessage = '网络异常，请稍后重试'
} = {}) {
  const request = axios.create({ baseURL, timeout })
  const unauthorized = (message = '登录已过期，请重新登录') => {
    if (redirectOnUnauthorized) {
      localStorage.removeItem('token')
      localStorage.removeItem('userInfo')
      router.push('/login')
    }
    ElMessage.error(message)
  }
  request.interceptors.request.use((config) => {
    const token = localStorage.getItem('token')
    if (token) config.headers.Authorization = `Bearer ${token}`
    return config
  })
  request.interceptors.response.use(
    ({ data }) => {
      if (data?.code === 200) return data
      const message = data?.message || '操作失败'
      if (data?.code === 401) unauthorized(message)
      else ElMessage.error(message)
      return Promise.reject(new Error(message))
    },
    (error) => {
      if (error.response?.status === 401) unauthorized()
      else ElMessage.error(error.response?.data?.message || networkMessage)
      return Promise.reject(error)
    }
  )
  return request
}

export default createRequest()
