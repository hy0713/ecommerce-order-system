# 可选智能客服

此模块提供 FastAPI 会话、消息、工具配置和知识库接口。Java 网关将 /api/agent 转发至 127.0.0.1:18000，启动时为两个进程设置相同的 INTERNAL_TOKEN。请通过网关使用客服，直接请求服务端口会被拒绝。

在根目录执行 `./shop.ps1 start -Ai` 可准备 Python 虚拟环境、依赖与独立 Redis Stack。首次使用模型前，复制 .env.example 为 .env（已有文件请勿覆盖），填写 LLM_API_KEY、LLM_BASE_URL 和 LLM_MODEL。不要提交 .env、文档和模型缓存。多实例共享游客身份时配置相同的 GUEST_TOKEN_SECRET。

- 混合检索结合关键词与向量结果。运行 `assistant/.venv/Scripts/python.exe assistant/scripts/prefetch_model.py` 可提前准备本地模型，首次下载需要网络。
- 访客续聊时必须同时提交 session_id 和 guest_token。已登录用户只能访问自己的会话。工具、知识库需要管理员身份。
- 客服会话上下文先写 Redis，RabbitMQ 负责异步归档。消息队列不可用时回退到数据库。没有模型密钥时返回提示语。
- `./shop.ps1 verify -Ai` 使用隔离演示库并禁用付费模型。正常对话可能产生模型费用。
- 旧数据库中的文档若保存为绝对路径，迁移到新目录后需要核对路径或重新上传。
