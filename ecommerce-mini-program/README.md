# 拾单 · 买家小程序

1. 按[根目录说明](../README.md#本地启动)启动微服务，确认电脑能打开 http://127.0.0.1:8080/api/category/tree 并收到 code 200。
2. 在本目录运行 `npm ci` 和 `npm run build:mp-weixin`。持续开发时运行 `npm run dev:mp-weixin`。
3. 微信开发者工具导入 dist/build/mp-weixin，持续开发则导入 dist/dev/mp-weixin。默认使用游客 AppID，本地模拟器调试可在详情的本地设置中开启不校验合法域名。
4. 在「我的」注册普通账号并填写演示地址。商店支持立即购买和购物车两种方式。提交后点击模拟付款，后续由网页管理员发货和完成。下单超时时先在订单页确认是否已经生成订单。
5. 真机需修改 src/api.js 中的 gateway，保留 /api/ 结尾。手机上的 127.0.0.1 指向手机本身。正式环境请在 src/manifest.json 配置自己的小程序 AppID、HTTPS 地址及合法域名，启用域名校验后重新构建。

接口请求在 src/api.js，结算规则在 src/commerce.js，页面位于 src/pages。客服为可选功能，使用前需启动 Python 服务。
根目录的微信开发者工具配置可从 `project.config.example.json` 复制为同目录的 `project.config.json`，将 `YOUR_WECHAT_APPID` 换成本人的 AppID。该本地文件已被 Git 忽略。上述 uni-app 构建仍使用 `src/manifest.json`。
