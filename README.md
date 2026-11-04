# 轻量电商订单系统

从 Spring Boot 单体演进而来的电商项目，包含 Spring Cloud Alibaba 微服务后端、Vue 3 管理后台、微信小程序和 Python AI 客服。

核心业务覆盖商品浏览、购物车、创建订单、模拟支付、发货、取消订单及库存回补。重点实现数据库并发控制、跨服务失败补偿、超时订单处理和用户权限边界。

**当前开发主线是 `shop-parent/` 微服务版。** 根目录的 `src/` 与 `pom.xml` 自 2026-11-02 起冻结，保留为单体历史版本，不再同步主线功能和修复。

[系统设计](#系统设计) · [本地启动](#本地启动) · [AI-客服与小程序](#ai-客服与小程序) · [测试与验证](#测试与验证) · [目录与文档](#目录与文档)

## 功能概览

| 模块 | 已实现能力 |
| --- | --- |
| 用户与权限 | 注册、登录、退出；JWT 与 Redis 登录态校验；ADMIN/USER 角色；收货地址和默认地址管理 |
| 商品与分类 | 分类树、商品分页与筛选、上下架、库存调整、详情缓存 |
| 购物车与订单 | 单项勾选、数量修改、选中项下单、商品与地址快照、订单详情和分页、模拟支付、发货与完成 |
| 取消与补偿 | 用户取消、管理员取消、超时取消；库存回补、失败补偿流水及定时重试 |
| 管理后台 | 商品和分类管理、订单管理、经营概览、客服会话及知识库管理 |
| 微信小程序 | 14 个页面、5 个 Tab 入口，覆盖搜索、商品、购物车、订单、地址、个人中心与 AI 客服 |
| AI 客服 | 知识库上传与检索、会话历史、商品库存查询、订单查询、售后政策问答 |

订单状态为：

```text
待支付 ──模拟支付──→ 已支付 ──发货──→ 已发货 ──完成──→ 已完成
  │
  └──用户取消 / 管理员取消 / 超时取消──→ 已取消 ──→ 库存回补
```

支付为模拟接口；微信授权登录和售后申请目前为演示入口，未接入真实支付、openid 体系或完整售后业务。

## 系统设计

```mermaid
flowchart LR
    Web[Vue 3 管理后台] --> Gateway[Gateway :8080]
    Mini[uni-app 微信小程序] --> Gateway
    Gateway --> User[用户服务 :8081]
    Gateway --> Product[商品服务 :8082]
    Gateway --> Order[订单服务 :8083]
    Gateway --> Agent[FastAPI 客服 :8000]
    Order -. OpenFeign .-> User
    Order -. OpenFeign .-> Product
    User --> MySQL[(MySQL)]
    Product --> MySQL
    Order --> MySQL
    User --> Redis[(Redis :6379)]
    Product --> Redis
    Order --> RabbitMQ[RabbitMQ TTL / DLX]
    Agent --> MySQL
    Agent --> Stack[(Redis Stack :6380)]
    Agent --> RabbitMQ
    Agent --> LLM[OpenAI 兼容模型接口]
```

Nacos 负责 Java 服务注册与发现，当前未接入 Nacos 配置中心。AI 服务使用网关静态路由，查询商品和订单的工具再通过网关访问业务接口。两个前端都以网关为入口。

### 库存并发控制

扣库存时，在同一个数据库事务内执行 `SELECT ... FOR UPDATE`，读取并锁住商品行，再校验上架状态和库存、执行扣减。行锁持续到事务提交或回滚，更新语句保留 `stock >= quantity` 条件。

库存回补使用商品行锁和原子增量更新 `stock = stock + quantity`。扣减、回补均携带 `operationId`，商品服务在同一事务中写入 `stock_operation` 去重流水；同一业务操作重放不再重复改变库存，参数不一致则拒绝。当前主线已移除 Redisson 锁；库存变化仍递增 `version`，管理端更新继续使用 MyBatis-Plus 的 `@Version` 检测并发编辑冲突。

商品详情采用 Redis 缓存，正常结果缓存 30 分钟，空值缓存 5 分钟。加购校验和交易扣减读取数据库，不使用详情缓存中的库存作交易依据。商品写事务提交后才清除详情缓存，清除失败记录日志并依靠 TTL 过期；并发读回填仍可能短暂产生旧展示数据。

### 下单、取消与失败补偿

下单由订单服务调用用户服务校验地址、调用商品服务扣库存，再在本地事务中保存订单和明细、清理已结算购物车条目。商品名称、价格和收货信息保存为订单快照。创建订单必传 `requestId`，同用户同请求号复用订单结果；购物车结算通过行锁阻止不同请求重复消费同一批条目。立即购买直接传商品和数量，不改变购物车。

已捕获的下单失败会尝试回补成功扣减的商品；远程回补失败时，将任务通过独立事务写入 `stock_compensation`。任务以订单号、商品和业务类型建立唯一约束，重试时使用 `FOR UPDATE SKIP LOCKED` 抢占任务行，每条任务最多自动重试 10 次。

支付、取消、发货等状态变化通过带原状态条件的 UPDATE 完成。取消成功后，在事务提交后执行库存回补。超时消息和定时扫描共用取消逻辑，未命中待支付状态时不再重复回补。

管理端趋势和状态分布由数据库全量聚合，趋势补齐近 30 天空白日期；最近订单只查询 6 条，不再作为统计样本。

接口字段、升级迁移与剩余边界见 [七项修复说明](docs/correctness-2026-11-04.md)。

### 超时处理与权限

- **超时订单**：RabbitMQ 等待队列设置 30 分钟 TTL，到期进入死信消费队列；每 30 秒扫描超时待支付订单作为补充路径。消费重试耗尽后，消息进入失败队列供排查。
- **登录鉴权**：网关调用用户服务验证 JWT 签名和 Redis 登录态；匿名接口按 HTTP 方法和路径匹配。
- **身份传递**：网关剥离客户端传入的身份头，再注入已校验的用户信息；Java 业务服务校验内部令牌。
- **资源授权**：普通用户查询和操作本人订单、地址及会话；商品写操作、订单管理动作、知识库和工具管理要求管理员权限。
- **请求限流**：网关使用 Sentinel 对订单创建路径配置整体 QPS 和单 IP 限流。

### AI 客服

文档上传后通过 MQ 触发解析、分块和本地向量化；检索结合关键词/BM25 与向量召回，再使用 RRF 融合。默认返回 Top 3，同一文档最多保留 2 个片段，向量路相似度阈值为 0.5，可通过配置调整。

内置三个工具：`query_product_stock`、`query_order_status`、`query_after_sale_policy`。上下文存入 Redis，消息通过 MQ 异步归档到 MySQL；历史查询合并缓存与归档结果，补齐尚未落库的尾部消息。

AI 模块可选，Java 电商业务可以单独运行。Python 服务依赖网关注入身份，本地仅监听 `127.0.0.1:8000`。

## 技术栈

| 部分 | 技术 |
| --- | --- |
| Java 后端 | Java 17、Spring Boot 2.7.18、Spring Cloud 2021.0.8、Spring Cloud Alibaba 2021.0.5.0 |
| 服务治理 | Spring Cloud Gateway、OpenFeign、LoadBalancer、Nacos、Sentinel |
| 数据与消息 | MyBatis-Plus 3.5.3.1、MySQL 8、Redis 6.2、RabbitMQ 3.x |
| 管理后台 | Vue 3、Vite、Pinia、Element Plus、Axios |
| 微信小程序 | uni-app、Vue 3、Pinia、uView Plus |
| AI 客服 | Python 3.12、FastAPI、SQLAlchemy Async、LangChain、fastembed、Redis Stack / RediSearch |

具体依赖版本以各模块的 `pom.xml`、`package.json` 和 `requirements.txt` 为准。

## 本地启动

### 准备环境

当前一键脚本按 **Windows + Git Bash** 编写，使用 `cygpath`、Windows 端口检查和 `.venv/Scripts/python.exe`。Linux 或 macOS 可参考配置手动启动，不直接套用该脚本。

需要 JDK 17、Maven 3.9+、Node.js 22+、Docker Desktop，以及本地解压的 Nacos Server 2.2.3。AI 模块另外需要 Python 3.12。Node.js 22 用于兼容仓库中的浏览器验收脚本。

先启动 Docker Desktop，并将 Nacos 解压到可用目录，确认目录内有 `target/nacos-server.jar`。下面命令均在 Git Bash 中执行：

```bash
git clone https://github.com/hy0713/ecommerce-order-system.git
cd ecommerce-order-system

# 构建微服务并执行测试；不要在根目录直接构建冻结的单体
mvn -f shop-parent/pom.xml package

# 安装管理后台依赖
npm --prefix shop-web ci

# 改成自己的 Nacos 解压目录
export NACOS_HOME="/e/tools/nacos-2.2.3"

# 启动中间件、Nacos、Java 服务和已准备好的前端/AI 模块
bash start-all.sh all
```

也可在仓库根目录使用 Maven Wrapper：`./mvnw -f shop-parent/pom.xml package`；Windows PowerShell 对应 `./mvnw.cmd -f shop-parent/pom.xml package`。

脚本通过 [Docker Compose](shop-parent/docker-compose.yml) 启动 MySQL、Redis 和 RabbitMQ，并执行幂等数据库迁移。Nacos 单独从本地目录启动；AI 的 Redis Stack 需按下一节另行准备。首次初始化的分类和商品来自 [`sql/data.sql`](sql/data.sql)。

| 命令 | 行为 |
| --- | --- |
| `bash start-all.sh all` | 完整演示环境；未准备 AI 虚拟环境或前端依赖时会提示并跳过对应模块 |
| `bash start-all.sh micro` | 中间件、Nacos 和 Java 微服务 |
| `bash start-all.sh mono` | 复现已冻结的单体，需另行构建单体 JAR，且不能与网关同时运行 |
| `bash stop-all.sh` | 停止应用进程，保留中间件容器 |
| `bash stop-all.sh --with-docker` | 同时停止中间件容器 |

旧路径 `scripts/start-all.sh` 仅转发到根启动脚本，启动逻辑统一维护。日志位于 `logs/`。

### 访问地址

| 服务 | 本地地址 |
| --- | --- |
| 管理后台 | http://localhost:5173 |
| 网关 | http://localhost:8080 |
| 用户 / 商品 / 订单 API 文档 | http://localhost:8081/doc.html / http://localhost:8082/doc.html / http://localhost:8083/doc.html |
| Nacos | http://localhost:8848/nacos |
| RabbitMQ Management | http://localhost:15672 |
| AI API 文档 | http://localhost:8000/docs |

本地演示账号为 `admin / 123456`。启动脚本会注入开发用 JWT 密钥和内部令牌，Compose 也包含演示密码；这些配置仅供本地使用。手动启动服务时，须自行提供一致的 `JWT_SECRET` 和 `INTERNAL_TOKEN`，缺失时应用拒绝启动。

## AI 客服与小程序

### 启用 AI 客服

在已准备好 Java 环境的基础上，创建独立 Redis Stack 容器，然后安装 Python 依赖：

```bash
docker run -d --name redis-stack \
  -p 127.0.0.1:6380:6379 \
  -v ecommerce-agent-redis:/data \
  redis/redis-stack-server:7.2.0-v10

cd ecommerce-agent-python
py -3.12 -m venv .venv
.venv/Scripts/python.exe -m pip install -r requirements.txt
cp .env.example .env
# 编辑 .env，填写 LLM_API_KEY；可按需修改 LLM_BASE_URL 和 LLM_MODEL
.venv/Scripts/python.exe scripts/prefetch_model.py
cd ..

bash start-all.sh all
```

Java 使用普通 Redis 的 6379 端口；AI 使用带 RediSearch 的 Redis Stack 6380 端口，二者配置分开。模型接口默认采用 DeepSeek 的 OpenAI 兼容协议。完整配置、接口与依赖降级行为见 [AI 客服说明](ecommerce-agent-python/README.md)。

### 编译微信小程序

```bash
npm --prefix ecommerce-mini-program ci
npm --prefix ecommerce-mini-program run build:mp-weixin
```

在微信开发者工具中导入 `ecommerce-mini-program/dist/build/mp-weixin`。本地开发需要相应网络配置；真机使用时，须将请求配置中的 `localhost` 改成设备可访问的服务地址。编译通过不代表已完成真机验收，详见 [小程序说明](ecommerce-mini-program/README.md)。

## 测试与验证

最近一次代码验证为 **2026-11-04**，详细范围见 [七项修复与验证记录](docs/correctness-2026-11-04.md)；此前的结构调整见 [精简记录](docs/refactoring-2026-11-02.md)：

| 检查 | 结果 |
| --- | --- |
| Java 自动化测试 | 54 个用例通过，覆盖鉴权、地址、结算并发去重、直购、统计、库存幂等、提交后缓存失效与失败补偿 |
| 前端公共逻辑 | 15 个 Node 用例通过，覆盖请求协议、分页竞态、结算重试、直购、统计来源与游客凭证 |
| Python | 混合检索 44 项断言、身份权限 31 项断言、重构回归 2 个、会话与投递可靠性回归 10 个测试通过 |
| 构建 | 微服务 JAR 打包、Vue 生产构建、微信小程序编译通过 |
| 启动脚本 | Bash 语法和兼容入口转发检查通过 |

库存测试在 **H2 MySQL 模式**下执行真实 Mapper SQL 和 Spring 事务：20 次并发请求跨两个服务实例，初始库存 5 时仅 5 次扣减成功。另覆盖重复回补仅执行一次、旧版本编辑冲突、流水失败事务回滚，以及提交后缓存清除。订单测试覆盖两实例同时结算和 150 条订单的统计聚合。这些结果不能替代真实 MySQL 的锁等待、死锁和跨服务集成验证。

```bash
# 仓库根目录：Java 与前端公共逻辑
mvn -f shop-parent/pom.xml test
node --experimental-vm-modules --test scripts/frontend-regression.cjs

# Python 回归：不调用付费模型
cd ecommerce-agent-python
.venv/Scripts/python.exe scripts/test_hybrid_retrieval.py
.venv/Scripts/python.exe scripts/test_agent_identity.py
.venv/Scripts/python.exe scripts/test_refactor.py
.venv/Scripts/python.exe scripts/test_reliability.py
```

运行中的环境还可使用以下脚本，但当前库存重构后尚未重新完成全链路验收：

| 脚本 | 使用条件与影响 |
| --- | --- |
| `shop-parent/scripts/smoke-test-ms.sh` | 依赖运行中的微服务和种子数据；有一处订单列表 HTTP 403 期望与当前接口行为不符，断言待校正 |
| `shop-parent/scripts/concurrency-test-ms.sh` | **会清空订单主表、明细表并重置测试商品库存，仅限可丢弃的本地演示数据库** |
| `ecommerce-agent-python/scripts/smoke_test.sh` | 在 AI 模块目录执行；包含真实模型请求，可能产生费用 |
| `shop-web/e2e-check.js` | 在 Web 模块目录执行；需要本机 Chrome 和运行中的服务，包含真实下单及模型请求 |

上述最近一次验证未调用付费模型，也未进行真实浏览器、微信开发者工具或真机的页面交互验收。

## 实现边界

- 跨服务下单采用条件更新、失败回补和补偿重试，没有接入 Outbox、Saga 或 Seata。远端提交但响应丢失、本地提交阶段失败或进程崩溃等窗口仍需进一步处理，不承诺 Exactly Once。
- 经营概览按订单金额汇总并排除已取消订单，包含待支付订单，不作为实际收款或财务结算指标。
- 微信登录、支付与售后流程保留演示边界；没有接入完整的生产电商能力。
- AI 检索采用本地嵌入、关键词召回与 RRF，没有独立重排模型或完整的回答质量评测。

## 目录与文档

```text
shop-parent/                 微服务主线：common、gateway、user、product、order
shop-web/                    Vue 管理后台
ecommerce-mini-program/      uni-app 微信小程序
ecommerce-agent-python/      Python AI 客服
sql/                         初始化数据与增量迁移
scripts/                     兼容启动入口、历史单体脚本及前端回归
docs/                        主线修改和验证记录
src/ + 根 pom.xml            已冻结的单体历史版本
start-all.sh / stop-all.sh   当前统一启停入口
```

- [微服务设计与运行说明](shop-parent/README.md)
- [管理后台说明](shop-web/README.md)
- [AI 客服说明](ecommerce-agent-python/README.md)
- [微信小程序说明](ecommerce-mini-program/README.md)
- [冻结单体说明](src/README.md)
- [2026-11-02 精简与验证记录](docs/refactoring-2026-11-02.md)
