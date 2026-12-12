# 拾单｜电商订单微服务

拾单是一套能在本地跑通交易流程的电商系统。买家用微信小程序下单，商家在网页后台处理同一笔订单。可以用它观察购物车如何结算、重复请求如何去重，以及取消订单后库存如何恢复。

**Java 17 · Spring Boot 2.7 · Spring Cloud Alibaba · MySQL 8 · Redis · RabbitMQ · Vue 3 · uni-app**

[快速开始](#快速开始) · [第一笔订单](#第一笔订单) · [架构与源码](#架构与源码) · [测试与性能](#测试与性能) · [排查问题](#排查问题)

## 快速开始

### 1. 准备环境

一键启动脚本面向 Windows。首次启动需要联网下载镜像和依赖。

| 需要安装 | 用途 |
| --- | --- |
| Docker Desktop，包含 Docker Compose | 运行 MySQL、Redis、RabbitMQ |
| JDK 17 | 构建和运行 Java 服务。请设置 `JAVA_HOME` |
| Python 3.12 | 管理本地进程。确认终端能执行 `python` |
| Node.js 22+ 和 npm | 运行网页后台、编译小程序 |
| 微信开发者工具 | 体验买家端时使用 |

Maven 3.9 和 Nacos 可选。没有本机 Maven 时脚本会使用仓库中的 [Maven Wrapper](backend/mvnw.cmd)。默认通过本地固定地址发现服务。购物流程不需要模型密钥。

### 2. 双击启动

下载并解压仓库，或者在终端执行以下命令。

```powershell
git clone https://github.com/hy0713/ecommerce-order-system.git
cd ecommerce-order-system
```

在项目根目录双击 **[一键启动.bat](一键启动.bat)**。脚本会尝试唤起 Docker Desktop，检查小程序和后端是否需要编译，启动中间件、四个 Java 服务和网页后台。网页代理连通后会尝试打开浏览器。

| 本地入口 | 使用方式 |
| --- | --- |
| [商家工作台](http://127.0.0.1:5173/) | 以启动窗口的 `Web` 地址为准。新演示库默认管理员为 `admin`，密码为 `123456` |
| [网关分类接口](http://127.0.0.1:8080/api/category/tree) | 正常时返回 JSON，业务字段 `code` 为 `200` |
| 买家小程序 | 在微信开发者工具中导入 `ecommerce-mini-program/dist/build/mp-weixin`，注册普通账号 |

保留启动窗口。如果 Windows 保留了 5173 或已有程序占用它，脚本会尝试 15173，再由系统分配可用端口。重复双击会打开当前地址。结束时双击 **[一键停止.bat](一键停止.bat)**，脚本会关闭一键启动的应用并停止本项目容器，保留数据卷。

> 默认密码仅用于本地演示。首次建库前可通过 `SHOP_ADMIN_PASSWORD` 指定初始密码。修改这个变量不会重置已有账号。

### 3. 按需启用客服

如需智能客服，将 [assistant/.env.example](assistant/.env.example) 复制为 `assistant/.env`，填写模型配置后重新启动。已有配置请勿覆盖。双击启动时检测到该文件会自动启用客服和 Redis Stack。未配置模型密钥时，聊天返回回退提示。正常模型调用可能产生费用。

详见 [客服配置与知识库](assistant/README.md)。仅需购物功能时，可在 PowerShell 使用 `.\shop.ps1 start`。

## 第一笔订单

| 步骤 | 操作 | 预期结果 |
| --- | --- | --- |
| 1 | 商家在「商品管理」查看上架商品。空库先新增分类，再新增有库存的商品 | 小程序能搜索到该商品 |
| 2 | 买家在「我的」注册账号，添加演示收货地址 | 结算时可以选择该地址 |
| 3 | 加入购物车、勾选商品、核对金额并提交 | 生成待支付订单，已结算条目从购物车移除 |
| 4 | 买家点击「模拟付款」 | 订单变为待发货，不会真实扣款 |
| 5 | 商家刷新经营概览，进入「待发货」，核对订单号与收货信息后发货 | 买家在订单页看到已发货 |
| 6 | 模拟买家签收后，商家在后台完成订单 | 双方都能查看已完成订单 |

再试一次「立即购买」，这次在付款前取消。比较前后库存，并确认购物车里其他商品没有变化。若提交超时，先查看订单列表，避免重复购买。

**统计口径**　经营概览的订单金额包含待支付订单，排除已取消订单。它与实际收款金额可能不同。

## 架构与源码

```mermaid
flowchart LR
    Web[Vue 商家后台] --> Gateway[Gateway 8080]
    Mini[微信小程序] --> Gateway
    Gateway --> User[用户 8081]
    Gateway --> Product[商品 8082]
    Gateway --> Order[订单 8083]
    Gateway --> AI[可选客服 18000]
    Order -->|校验收货地址| User
    Order -->|扣减与回补库存| Product
    Order -->|发布延迟消息| MQ[RabbitMQ]
    MQ -->|到期检查| Order
    User --> SQL[(MySQL)]
    Product --> SQL
    Order --> SQL
    User --> Redis[(Redis)]
    Product --> Redis
    AI --> Search[(Redis Stack)]
```

### 从下单接口读起

1. **鉴权**　[网关过滤器](backend/shop-gateway/src/main/java/com/ecommerce/filter/AuthGlobalFilter.java) 清除客户端自报的身份头，向用户服务校验令牌。普通买家只能查看自己的订单，发货、完成和经营统计需要管理员权限。
2. **结算**　[Checkout](backend/shop-order/src/main/java/com/ecommerce/service/impl/Checkout.java) 按用户和请求号锁定结算记录。重试同一请求可以取回已有结果。购物车结算会锁定已勾选条目，立即购买则直接传商品和数量。
3. **库存**　[Inventory](backend/shop-product/src/main/java/com/ecommerce/service/impl/Inventory.java) 在事务内锁定商品行，检查库存和操作流水。相同操作重试时复用原记录，订单保存商品、价格与收货地址快照。
4. **状态与补偿**　[订单服务](backend/shop-order/src/main/java/com/ecommerce/service/impl/OrderServiceImpl.java) 按原状态更新订单，防止付款与取消同时生效。取消提交后执行回补，失败时由[补偿服务](backend/shop-order/src/main/java/com/ecommerce/service/StockCompensationService.java)自动重试，最多 10 次。超时处理同时使用消息队列和定时扫描。
5. **查询**　[OrderQueries](backend/shop-order/src/main/java/com/ecommerce/service/impl/OrderQueries.java) 批量查询订单明细，按状态聚合经营数据，补齐近 30 天的趋势。

| 目录 | 内容 |
| --- | --- |
| [backend](backend/) | Java 聚合工程，包含公共契约、网关、用户、商品和订单模块 |
| [shop-web](shop-web/) · [ecommerce-mini-program](ecommerce-mini-program/) | 商家后台和买家小程序 |
| [assistant](assistant/) | FastAPI 客服、会话归档、知识库、混合检索和工具管理 |
| [infra](infra/) | [Docker Compose](infra/compose.yaml)、[建表脚本](infra/sql/schema.sql)、[演示数据](infra/sql/data.sql)和历史迁移 |
| [tools](tools/) | 本地启动、自动化验收与性能测试 |

启动后可查阅 [用户与地址 API](http://127.0.0.1:8081/doc.html)、[商品与库存 API](http://127.0.0.1:8082/doc.html)、[购物车与订单 API](http://127.0.0.1:8083/doc.html)。客户端统一访问网关。

## 测试与性能

### 常用命令

在项目根目录的 PowerShell 中执行。启动和验收命令会占用同一组端口，切换前请先停止上一次运行。

| 命令 | 作用 |
| --- | --- |
| `.\shop.ps1 start` | 使用新版低内存配置启动 Java 服务和网页后台，与双击启动的 JVM 参数相同 |
| `.\shop.ps1 start -Compact` | 使用上一版低内存参数。需要标准配置时改用 `-Standard` |
| `.\shop.ps1 start -Ai` | 额外准备 Python 虚拟环境并启动客服 |
| `.\shop.ps1 start -Nacos` | 使用已运行的 Nacos，按需设置 `NACOS_ADDR` 和 `NACOS_NAMESPACE` |
| `.\shop.ps1 verify -Ai` | 构建并运行测试，再经网页代理执行[网关验收](tools/verify.py)，包含客服回退流程，禁用付费模型调用 |
| `.\shop.ps1 bench` | 测量延迟、工作集和吞吐量。添加 `-Compact` 或 `-Standard` 可对照不同配置 |
| `.\shop.ps1 pack` | 构建后端、运行 Java 测试，生成并校验 `output/shop-backend.tar.xz`，无需启动 Docker |
| `.\shop.ps1 stop` | 停止 Docker 中间件。命令行启动的应用请先在原窗口按 Ctrl+C 退出 |

只跑单项测试可使用 `.\backend\mvnw.cmd -f backend/pom.xml test` 或 `node --test tools/frontend-regression.cjs`。完整验收会写入演示账号和订单，请使用独立测试库。

### 后端打包与还原

在项目根目录运行 `.\shop.ps1 pack`。压缩包只收录公共模块和四个服务的 JAR，适合备份或传输已构建的 Java 程序。它不包含数据库、配置密钥、前端、客服和运行环境。脚本逐个比对解压内容与原文件的 SHA-256，通过后才替换旧包。

要检查文件，可在一个新的空目录中解压。以下命令从项目根目录运行，目标目录应当尚不存在。

```powershell
python -m tarfile -e output/shop-backend.tar.xz output/restored
```

解压后保留 `backend/shop-*/target/` 目录结构。日常双击启动直接使用项目中的 JAR，无需先打包或解压。

### 本地验证记录

54 个 Java 用例、7 个前端回归用例、6 个启动和打包测试通过。独立 Docker 环境中已通过网页代理和网关验证下单重试、权限隔离、付款、发货、完成、两种取消方式和库存回补。客服验证使用回退回复。微信真机、外部 Nacos 和付费模型尚未验收。

| 同一组 JAR，各跑三轮取中位数 | 上版参数 `-Compact` | 当前默认参数 |
| --- | ---: | ---: |
| 四个 Java 进程工作集合计 | 686.1 MiB | 661.0 MiB |
| 商品分页中位延迟 | 8.48 ms | 8.10 ms |
| 订单统计中位延迟 | 10.88 ms | 10.88 ms |
| 商品分页吞吐量，4 个客户端 | 601.8 次/秒 | 592.6 次/秒 |

本机短测中，默认配置减少约 3.7% 的 Java 工作集，商品分页吞吐量中位数低约 1.5%。工作集不含 Docker、网页和 Python。依赖精简后，五个 JAR 合计从 232.9 MiB 降到 225.7 MiB，打包后为 65.9 MiB。压缩只节省传输和归档空间。详见[测试方法与完整结果](tools/RESULTS.md)。

## 排查问题

- **后台打不开**　检查 `docker ps` 与 `.run/` 下对应服务的日志。默认使用独立 Compose 项目 `shop-rebuild`。MySQL、业务 Redis、RabbitMQ、RabbitMQ 管理页面和 Redis Stack 分别使用本机端口 13306、16379、15673、25673、16380。
- **小程序导入目录不存在**　执行 `npm --prefix ecommerce-mini-program ci`，再执行 `npm --prefix ecommerce-mini-program run build:mp-weixin`。手机的 127.0.0.1 指向手机自身，真机需配置可访问的 HTTPS 网关、合法域名和 AppID。详见[小程序说明](ecommerce-mini-program/README.md)。
- **重启后要求重新登录**　启动器默认生成临时 JWT 密钥和内部令牌。正式部署时请统一配置 `JWT_SECRET` 与 `INTERNAL_TOKEN`，更换演示凭证并限制内部端口访问。
- **找不到旧订单**　新环境使用独立数据卷，旧库不会自动迁移。先单独备份数据库，在副本上核对[角色与补偿表迁移](infra/sql/migration_2026_09.sql)和[结算及库存流水迁移](infra/sql/migration_2026_11.sql)。不要向现有业务库重复导入演示数据。
