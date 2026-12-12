# 拾单 · 电商订单微服务系统

用微信小程序买一件商品，再到网页后台处理同一笔订单。这个项目把买家、商家和后端服务串在一起，适合从一笔订单入手学习 Spring Cloud 微服务。

**支付为模拟操作，不会真实扣款。** 首次体验只需启动 Java 微服务和两个客户端，AI 客服可以稍后配置。

[本地启动](#本地启动) · [完成第一笔订单](#完成第一笔订单) · [系统架构](#系统架构) · [常见问题](#常见问题) · [开发与测试](#开发与测试)

## 两个入口

| 使用者 | 入口 | 可以做什么 |
| --- | --- | --- |
| 买家 | [微信小程序](ecommerce-mini-program/README.md) | 注册、浏览分类、搜索商品、管理地址、购物车结算、立即购买、模拟付款、取消和查看订单 |
| 商家 | [网页工作台](shop-web/README.md) | 管理分类、商品和库存，查看订单金额与状态分布，处理取消、发货和完成订单 |
| 客服使用者 | [可选的 AI 服务](ecommerce-agent-python/README.md) | 买家咨询商品与订单，商家管理会话和知识库 |

## 本地启动

以下步骤适用于 **Windows + Git Bash**。启动脚本依赖 Windows 端口检查和 Git Bash 的路径转换。所有命令从仓库根目录执行。

### 1. 准备环境

| 工具 | 要求 |
| --- | --- |
| JDK、Maven | JDK 17、Maven 3.9+，也可以使用仓库中的 Maven Wrapper |
| Node.js、npm | Node.js 22+，使用 npm 安装锁文件中的依赖 |
| Docker Desktop | 先启动引擎，确认 `docker ps` 能正常返回 |
| Nacos Server | 解压 2.2.3，确认安装目录下存在 `target/nacos-server.jar` |
| 微信开发者工具 | 用于导入编译后的小程序 |

### 2. 获取代码并构建

```bash
git clone https://github.com/hy0713/ecommerce-order-system.git
cd ecommerce-order-system

bash ./mvnw -f shop-parent/pom.xml package
npm --prefix shop-web ci
npm --prefix ecommerce-mini-program ci
npm --prefix ecommerce-mini-program run build:mp-weixin
```

已安装 Maven 时也可执行 `mvn -f shop-parent/pom.xml package`。**微服务工程位于 shop-parent**，根目录的 pom.xml 属于保留的历史单体。

### 3. 启动服务

将下面的路径换成本机的 Nacos 安装目录。比如 Windows 的 `E:\tools\nacos-2.2.3` 在 Git Bash 中写作 `/e/tools/nacos-2.2.3`。

```bash
export NACOS_HOME="/e/tools/nacos-2.2.3"
bash start-all.sh all
```

脚本会启动 MySQL、Redis、RabbitMQ，应用数据库迁移，并启动 Nacos、微服务和已安装依赖的网页后台。未配置 Python 环境时可以跳过 AI 服务。已有数据库请先备份。

打开 [商品分类接口](http://localhost:8080/api/category/tree)，看到 `code` 为 `200` 后，再打开 [商家工作台](http://localhost:5173)。如果页面打不开，请查看仓库下的 `logs/`。

### 4. 导入微信小程序

1. 打开微信开发者工具，导入仓库中的 **ecommerce-mini-program/dist/build/mp-weixin** 目录。
2. 本地模拟器可使用游客模式，在开发者工具的本地设置里临时关闭合法域名校验。
3. 打开「商店」，核对商品是否与网页后台一致。首次初始化的示例商品见 [sql/data.sql](sql/data.sql)。

如需真机调试，请先阅读[小程序网络配置](ecommerce-mini-program/README.md)。手机上的 127.0.0.1 指向手机自身。

## 完成第一笔订单

| 步骤 | 在哪里操作 | 操作与预期结果 |
| --- | --- | --- |
| 1 | 网页后台 | 用本地演示账号 `admin`、密码 `123456` 登录。确认有已上架、库存大于零的商品。空库先建分类，再新增商品。 |
| 2 | 小程序 → 我的 | 注册普通买家账号，添加一条演示收货地址。请使用虚构信息。 |
| 3 | 小程序 → 商店 | 打开商品详情，选择数量并加入购物车。也可点「立即购买」跳过购物车。 |
| 4 | 小程序 → 购物车 | 勾选商品，点击「去结算」，核对地址和金额并提交。此时订单为「待支付」。 |
| 5 | 小程序 → 订单详情 | 点击「模拟付款」，确认后状态变为「待发货」。 |
| 6 | 网页后台 → 经营概览 | 刷新后点击「待发货」，按订单号找到这笔订单，核对明细并确认发货。 |
| 7 | 网页后台 → 订单处理 | 在「已发货」中模拟买家签收，由管理员完成订单。小程序重新进入订单页查看结果。 |

再下一笔订单，试试在付款前取消。取消后可以在后台查看库存回补情况。**概览中的订单金额包含待支付订单，排除已取消订单**，因此会与实际收款金额不同。

## 系统架构

```mermaid
flowchart LR
  Web[Vue 3 商家后台] --> Gateway[网关 8080]
  Mini[uni-app 微信小程序] --> Gateway
  Gateway --> User[用户服务 8081]
  Gateway --> Product[商品服务 8082]
  Gateway --> Order[订单服务 8083]
  Gateway --> Agent[可选 AI 客服 8000]
  Order -->|校验收货地址| User
  Order -->|扣减与回补库存| Product
  Order --> MQ[RabbitMQ]
  MQ -->|超时取消| Order
  User --> DB[(MySQL)]
  Product --> DB
  Order --> DB
  User --> Cache[(Redis)]
  Product --> Cache
  Agent --> Search[(Redis Stack)]
```

后端采用 Java 17、Spring Boot 2.7、Spring Cloud Alibaba、OpenFeign 和 MyBatis-Plus。Nacos 负责服务注册与发现。两个客户端统一通过网关访问业务接口。

### 一笔订单如何处理

- **身份与权限**。网关校验 JWT 和 Redis 登录态。普通买家只能查看自己的订单，发货、完成订单和经营统计由管理员操作。
- **提交与重试**。小程序提交收货地址和请求号 `requestId`。同一用户重试相同请求时，订单服务复用已有结果。立即购买额外传商品和数量，购物车结算读取已勾选的条目。
- **库存与快照**。商品服务在数据库事务中锁定商品行，校验库存并扣减。订单保存商品、价格与地址快照。库存操作使用 `operationId` 去重。
- **取消与补偿**。待支付订单可由买家或管理员取消。RabbitMQ 延迟消息和定时扫描处理超时订单。取消提交后回补库存，失败任务写入补偿表并重试。

详见[微服务说明](shop-parent/README.md)和[订单一致性与补偿边界](docs/correctness-2026-11-04.md)。

## 常见问题

| 现象 | 优先检查 |
| --- | --- |
| Docker 连接失败 | 启动 Docker Desktop，等待引擎就绪后运行 `docker ps`。 |
| 启动脚本找不到 Nacos | 在当前 Git Bash 执行 `ls "$NACOS_HOME/target/nacos-server.jar"`，确认目录层级正确。 |
| 后台无法登录或接口报错 | 检查 [Nacos](http://localhost:8848/nacos) 中的服务注册情况和 `logs/`。买家账号请在小程序使用。 |
| 小程序没有商品 | 先检查网关分类接口，再核对 [api.js](ecommerce-mini-program/src/api.js) 中的地址、模拟器域名设置及商品上架状态。 |
| 提交订单时网络超时 | 先查看订单列表，确认订单是否已生成，避免重复购买。 |
| 客服无法连接 | 检查独立的 Python 服务和 Redis Stack。普通购物流程可以继续使用。 |

## 开发与测试

```bash
# 只启动基础设施和 Java 微服务
bash start-all.sh micro

# 分别在独立终端启动需要开发的客户端
npm --prefix shop-web run dev
npm --prefix ecommerce-mini-program run dev:mp-weixin
```

小程序开发模式导入 `ecommerce-mini-program/dist/dev/mp-weixin`。已通过 `all` 启动网页后台时，无需再运行网页开发命令。

```bash
# 后端测试、前端回归和两端构建
bash ./mvnw -f shop-parent/pom.xml test
node --test scripts/frontend-regression.cjs
npm --prefix shop-web run build
npm --prefix ecommerce-mini-program run build:mp-weixin

# 结束演示，以下两条按需选择其一
bash stop-all.sh
bash stop-all.sh --with-docker
```

第一条停止应用并保留中间件，第二条同时停止中间件。前端回归覆盖金额计算、结算重试、直购参数、订单状态、分类与登录失效。完整验收还需连接真实微服务，在微信开发者工具中执行上面的订单流程。

### 可选 AI 客服

按 [Python 服务说明](ecommerce-agent-python/README.md) 准备 Python 3.12、Redis Stack 和模型配置。业务 Redis 默认使用 6379，AI 检索使用 6380。模型请求可能产生费用，密钥请仅放在本地环境配置中。

### 常用链接

- 接口文档 · [用户与地址](http://localhost:8081/doc.html) / [商品与分类](http://localhost:8082/doc.html) / [购物车与订单](http://localhost:8083/doc.html) / [AI 客服](http://localhost:8000/docs)
- 本地管理 · [Nacos](http://localhost:8848/nacos) / [RabbitMQ](http://localhost:15672)
- 源码入口 · [微服务](shop-parent/) / [网页后台](shop-web/src/) / [小程序页面](ecommerce-mini-program/src/pages/) / [数据库脚本](sql/) / [历史单体](src/README.md)

> 演示账号、Compose 密码和启动脚本注入的开发密钥仅供本地使用。部署前请更换凭证，确保服务间的 `JWT_SECRET` 和 `INTERNAL_TOKEN` 配置一致，并为小程序配置正式 AppID、HTTPS 与合法域名。
