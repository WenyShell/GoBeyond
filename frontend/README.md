# GoBeyond-去远方 · 前端

GoBeyond 旅游平台的用户端页面，基于 Vue 3 + Vue Router 4 + Axios 构建，包含首页、目的地、精选线路、详情页、登录注册、个人中心以及**智能旅行助理**抽屉。

## 功能一览

- **首页**：轮播 Banner、当季热门目的地、在售精选线路、服务流程说明。
- **目的地**：搜索、标签筛选、收藏；详情页展示气候温度与出游热度曲线、必玩地标 Top 3、专属咨询表单。
- **精选线路**：价格区间与主题标签筛选、搜索、收藏；详情页展示行程亮点、每日行程、出发日期与人数选择、立即预订。
- **用户**：注册、图形验证码登录、邮箱验证码找回密码、个人中心（订单、消费与订单趋势图、咨询记录、收藏、资料与密码修改）。
- **旅行助理**（`src/components/AiAssistant.vue`）：
  - SSE 流式对话与实时工具进度（`src/utils/chatStream.js` 解析 `status / delta / done / error` 事件）；
  - Markdown 安全渲染（`src/utils/markdown.js`，`markdown-it` + `DOMPurify`）；
  - 互动卡片（`src/utils/aiCards.js`）：定制行程卡、可勾选行前打包清单、线路列表 / 对比卡、订单与咨询草稿卡、回执卡、我的记录卡等；
  - 语境追问胶囊与带参站内跳转（`src/utils/aiNavigation.js`）；
  - 实时中文语音转文字（`src/utils/speechInput.js`，基于浏览器 Web Speech API）；
  - 宽屏阅读模式、清空对话、外部模型配置面板。

## 界面截图

| 首页 | 智能助理对话 |
| --- | --- |
| ![首页](../docs/screenshots/01-home.png) | ![智能助理](../docs/screenshots/07-ai-top.png) |

| 定制行程卡 | 行前打包清单 |
| --- | --- |
| ![定制行程卡](../docs/screenshots/08-ai-itinerary-card.png) | ![行前打包清单](../docs/screenshots/09-ai-packing-card.png) |

更多截图见仓库根目录 `docs/screenshots/`。

## 技术栈

- Vue 3（Options API + Composition 混用）
- Vue Router 4
- Axios
- markdown-it + DOMPurify
- toastify-js
- Vue CLI 5

## 目录结构

```
frontend/
├── public/                      # 静态资源与图片占位
├── src/
│   ├── api/                     # 接口封装
│   │   ├── index.js             # 各模块接口定义
│   │   └── request.js           # Axios 实例与拦截器
│   ├── assets/styles/           # 全局样式
│   ├── components/
│   │   ├── AiAssistant.vue      # 智能旅行助理抽屉
│   │   ├── BrandLogo.vue        # 品牌 Logo
│   │   ├── Header.vue / Footer.vue
│   │   ├── InquiryForm.vue      # 行程咨询表单
│   │   ├── TrendChart.vue       # 消费与订单趋势图（SVG）
│   │   └── ui/                  # 通用 UI 组件
│   ├── router/                  # 路由与登录守卫
│   ├── utils/                   # 智能助理、语音、Markdown、收藏等工具
│   ├── views/                   # 页面组件
│   └── main.js
├── test/                        # node:test 单元测试
├── vue.config.js                # 开发代理与别名配置
└── package.json
```

## 本地运行

```bash
npm install
npm run serve -- --port 8081
```

打开 <http://localhost:8081/>。`vue.config.js` 已配置代理：

- `/api` → `http://localhost:8082`
- `/images` → `http://localhost:8082`

请先在仓库根目录启动后端服务（`./mvnw spring-boot:run`）。

## 构建

```bash
npm run build
```

构建产物输出到 `dist/`。

## 测试

```bash
node --test test/*.test.mjs
```

覆盖智能助理卡片与导航、SSE 解析、语音输入、日期与头像等工具函数。

## 环境变量

| 文件 | 变量 | 说明 |
| --- | --- | --- |
| `.env.development` | `VUE_APP_API_URL=/api` | 开发环境接口前缀（走代理） |
| `.env.production` | `VUE_APP_API_URL=https://api.gobeyond.com` | 生产环境接口地址，按实际部署修改 |

## 浏览器支持

Chrome / Edge / Safari / Firefox 现代版本。语音输入依赖浏览器 Web Speech API，推荐使用 Chrome 或 Edge，首次使用需允许麦克风权限。

## 许可证

MIT License
