# 重复实现精简与库存锁调整

日期：2026-11-02。按已确认的八项建议实施，微服务为持续维护主线。

## 实现范围

1. **冻结单体**：保留根 `pom.xml`、`src/main`、`src/test` 原样，仅在 `src/README.md` 标明冻结范围。历史版本不再同步主线修复；单体与微服务不可同时占用 8080。
2. **统一启动入口**：根 `start-all.sh` 支持 `all`、`micro`、`mono`、`stop`，默认 `all`。`scripts/start-all.sh` 只转发参数；停止统一委托根 `stop-all.sh`，PID 目录统一为 `logs/pids`。`mono` 仅供冻结版本复现，不会启动当前前端或 AI。
3. **请求封装**：Web 通过 `createRequest`、小程序通过 `createClient` 共享各自端内的协议处理。AI 保留 120 秒超时和仅提示登录的 401 策略，普通请求保留清登录态和跳转。小程序保留 Agent GET/DELETE 的 query 入参约定。移除未使用的 `ecom_token` 请求头，工具凭证仍通过请求体传递。
4. **列表复用**：五个列表页共用 `usePagination`，统一分页防重与旧响应丢弃；四个商品页面共用 `goods-grid`。页面自身的筛选、搜索历史和轮播图逻辑仍在页面内。
5. **取消订单**：用户和管理员入口共享内部取消步骤。用户归属检查、管理员入口授权、状态条件更新和提交后回补保持原语义。
6. **缓存单次读取**：商品详情读取一次缓存字符串，再通过 `RedisUtil.readObject` 解析，不再为同一缓存命中执行第二次 GET。
7. **AI 小范围清理**：工具调用字段只映射一次，响应与归档共用映射结果；后台建表重试复用 `_ensure_schema`；移除无调用的 `search_by_text` 和 `sync_redis_str`。微服务 Redis 工具中无调用的列表读取和 SETNX 包装也已移除。
8. **库存行锁**：移除 Redisson 的依赖、配置及代码。库存判断和扣减处于同一个 `@Transactional` 方法中，`SELECT ... FOR UPDATE` 锁持续到事务提交或回滚。回补使用原子增量 UPDATE，商品不存在时明确失败。

扣减 SQL 保留 `stock >= quantity`，不再比较 `version`。库存变化仍执行 `version = version + 1`，商品实体的 `@Version` 和管理端更新结果检查继续保护编辑操作，防止旧数据覆盖并发库存变更。

主线生产实现、配置和脚本的文本差异为 **新增 364 行、删除 882 行，净减少 518 行**，包括公共逻辑搬移和缩进调整；测试、文档及冻结单体不计入该口径。

## 已完成的验证

| 检查 | 结果与范围 |
| --- | --- |
| Java 回归 | 44 个用例，0 失败、0 错误、0 跳过。覆盖鉴权、地址变更、库存/缓存、订单创建与取消、补偿重试 |
| 库存 SQL/事务 | H2 MySQL 模式执行真实 Mapper 和 Spring 事务；20 次并发跨两个服务实例，库存 5 时仅 5 次扣减成功；并发回补无丢失更新；旧版本管理编辑被拒；缓存故障导致事务回滚 |
| 前端公共逻辑 | 9 个 Node 用例通过：Token、HTTP/业务 401、AI 超时、query 布尔值、Agent 调用约定、分页竞态和失败重试 |
| Python | 混合检索 44 项断言、身份与权限 31 项断言通过；新增工具记录及后台建表复用 2 个测试通过 |
| Web | Vite 生产构建通过，仍有现有的大 chunk 提示 |
| 小程序 | 微信小程序编译通过；编译产物确认 `goods-grid` 和嵌套 `goods-card` 正确注册 |
| 脚本 | 根启动、兼容入口和停止脚本通过 Bash 语法检查；两个启动入口的 `--help` 输出一致 |
| Java 打包 | 微服务全模块打包通过；检查商品运行 JAR，未包含 Redisson、旧 RedissonConfig 或测试用 H2 |
| 冻结检查 | `git diff -- src/main src/test pom.xml` 为空 |

首轮新增测试发现并修正了测试夹具中的 H2 清理方式和 MyBatis 实体元数据初始化问题；最终结果以上表为准。最终订单定向回归约 7.6 秒，随后跳过已通过的测试完成打包约 14.1 秒。

复现命令（使用 JDK 17）：

```bash
mvn -f shop-parent/pom.xml test
node --experimental-vm-modules --test scripts/frontend-regression.cjs
cd ecommerce-agent-python
.venv/Scripts/python.exe scripts/test_hybrid_retrieval.py
.venv/Scripts/python.exe scripts/test_agent_identity.py
.venv/Scripts/python.exe scripts/test_refactor.py
```

## 验证边界

- 本次没有运行真实 MySQL、Redis、RabbitMQ、Nacos 及网关的全链路验收：本机 MySQL 未监听，Docker 引擎未运行。
- H2 并发测试证明当前测试数据库上的 SQL/事务行为，不代表已完成 MySQL 锁等待、死锁及跨服务故障验证。
- 没有运行会清空订单表的既有并发脚本，没有改动业务数据。
- 没有进行微信开发者工具或真实浏览器的页面交互验收。
- Python 新测试对模型和业务 I/O 打桩；没有调用付费模型。
- 未改变既有跨服务补偿的能力边界，仍不承诺远端提交后响应丢失等故障窗口下的 Exactly Once。
