# GoBeyond · 去远方

一个带 **AI 旅行助理** 的全栈旅游平台：Spring Boot 4 + Spring AI + MyBatis + MySQL 提供后端接口，Vue 3 提供用户端页面。

游客可以浏览目的地和精选线路、在线提交行程咨询；登录后可以下单、管理订单、查看个人消费趋势。右下角的「旅行助理」支持流式对话、实时生成定制行程与行前打包清单，并能直接带条件跳转到站内线路和目的地页面。

![首页](docs/screenshots/01-home.png)

## 项目核心亮点

### 1. 旅游服务体验与多端精修
- **完整用户旅程**：覆盖目的地浏览、按价格/主题筛选精选线路、在线收藏与多线路对比（对比栏与对比抽屉）、定制咨询提交、下单/模拟支付/取消，以及个人中心的消费与订单趋势统计（SVG 自绘图表）。
- **收藏同步**：支持游客本地收藏，登录后通过 `/api/favorites/sync` 幂等合并至服务端，首页、目的地与线路详情页的收藏状态保持同步。
- **多端响应式与无障碍细节**：针对桌面端（1440px / 1024px）与移动端（390px / 320px）逐页走查精修，修复窄屏个人中心订单卡片与统计区横向溢出（2×2 网格），移动端可点击控件高度统一不低于 44px；自定义 `MessageBox` 替代原生 `confirm`，支持 Esc 关闭后焦点回到触发元素，移动端确认框采用左取消、右主按钮布局。
- **实景配图与版权溯源**：首页轮播与三亚、丽江、张家界、九寨沟、桂林、江南、大理、喀纳斯等目的地均采用实景图片，并在 [`src/main/resources/static/images/gobeyond/CREDITS.md`](src/main/resources/static/images/gobeyond/CREDITS.md) 中逐项标注作者、原始页面与 CC / CC0 许可。

### 2. 多信号混合推荐引擎
- **多路融合与可解释性**：由 `TourFeatureExtractor`、`ImplicitFeedbackProfiler`、`ItemCfEngine`、`HybridRecommender`、`DiversityReranker` 与 `ExplanationGenerator` 组成，融合内容特征、隐式行为画像与 ItemCF 协同过滤，经多样性重排后输出可解释推荐理由，支持显式偏好抽屉、换一组排除与相似灵感推荐。
- **快照刷新与行为上报解耦**：`recordBehavior` 行为写入与全局 `EngineSnapshot` 重建解耦；缓存失效仅标记刷新请求并继续提供最近可用快照，高频失效请求自动合并，重建失败触发 30 秒冷却退避，避免行为上报拖慢主链路。

### 3. 原生 Spring AI 智能旅行助理
- **Tool Calling 结合真实库数据**：基于 Spring AI 2.0.4（兼容 OpenAI 协议）封装 `AiTravelTools`，直接查询数据库中的目的地、线路、订单与咨询记录，生成定制行程卡、按气候与天数分组的可勾选打包清单、线路对比卡及订单/咨询草稿。
- **SSE 流式交互**：`POST /api/ai/chat/stream` 按 `status → delta → done` 实时推送工具进度与正文分片，前端使用 `markdown-it` + `DOMPurify` 过滤渲染，并支持浏览器 Web Speech API 中文语音输入。
- **管理员模型配置与降级兜底**：管理员可在界面配置外部模型（默认 DeepSeek），配置持久化至 `ai_model_config` 表热生效，支持连通性测试与一键恢复默认；API Key 读取时脱敏不回显，通过 `AiEndpoint` 与 `AiProviderHttpClient` 校验服务端点（默认拦截回环与非法地址），并按用户/会话隔离记忆；未配置或外部调用失败时自动降级到本地规则引擎 `local-fallback`。

### 4. 安全治理与性能优化
- **认证与权限边界**：`AuthInterceptor` 统一校验 JWT 并区分匿名放行与严格鉴权接口，支持 `gobeyond.security.jwt.*` 双密钥轮换过渡；`/api/admin/` 与 AI 模型配置接口通过 `requireAdmin` 明确 401/403 边界，前端按管理员角色隔离配置入口；启动时拒绝空的 CORS 白名单配置。
- **账号与验证码防护**：登录强制校验图形验证码，图形验证码、邮箱找回密码与接口限流均设有容量上限、尝试次数和冷却控制；前端区分登录 401 提示与会话过期跳转，429 限流时保留验证码输入。
- **查询与加载性能**：消除目的地列表与收藏列表的 N+1 查询；后端为 `/images/**` 与 `/api/images/**` 设置 7 天公共 `Cache-Control`；前端开发代理（`vue.config.js`）复用 HTTP Keep-Alive 连接池并直连 `127.0.0.1:8082`，避免冷启动并发加载图片时的 IPv6/IPv4 竞态与超时。

### 5. 工程化与质量保障
- **前后端自动化测试**：后端包含 23 个 JUnit 5 + Mockito 测试类（127 项用例），覆盖鉴权边界、账号与验证码安全、AI 会话与端点防护、推荐引擎、离线评估及快照并发刷新；前端包含 8 个 `node:test` 测试文件（55 项用例），覆盖流式解析、推荐与恢复逻辑及视觉走查回归。
- **清晰单仓与留档**：单仓统一管理后端源码、Vue 3 前端、幂等增量 SQL 迁移脚本、`CHANGELOG.md` 版本记录及桌面/移动端实景走查截图（`docs/screenshots/`）。

## 界面预览

| 热门目的地 | 目的地详情（气候与出游热度） |
| --- | --- |
| ![热门目的地](docs/screenshots/02-destinations.png) | ![目的地详情](docs/screenshots/03-destination-detail.png) |

| 精选线路 | 线路详情与预订 |
| --- | --- |
| ![精选线路](docs/screenshots/04-tours.png) | ![线路详情](docs/screenshots/05-tour-detail.png) |

## 智能旅行助理

旅行助理是这一版的重点功能，前后端都围绕它做了专门设计。

| 流式对话 + Markdown 排版 | 定制行程规划卡 |
| --- | --- |
| ![智能助理对话](docs/screenshots/07-ai-top.png) | ![定制行程卡](docs/screenshots/08-ai-itinerary-card.png) |

| 可勾选的行前打包清单 | 实时工具进度与流式输出 |
| --- | --- |
| ![行前打包清单](docs/screenshots/09-ai-packing-card.png) | ![流式输出](docs/screenshots/06-ai-streaming.png) |

### 它能做什么

- **SSE 流式输出**：`POST /api/ai/chat/stream` 按 `status → delta → done` 推送事件，页面能实时看到「理解需求 → 查询线路 → 生成行程单 → 生成装备清单」的进度和逐字打出的回答。
- **安全 Markdown 渲染**：回答按 GFM 排版（标题、列表、引用、表格），前端用 `markdown-it` + `DOMPurify` 过滤后再展示。
- **调用真实业务数据的 Tools**：查询目的地 / 线路 / 线路详情、对比线路、按预算和天数筛选线路、生成定制行程、生成行前装备清单、生成订单草稿或咨询草稿、查询我的订单与咨询记录。
- **互动卡片**：
  - `custom_itinerary` 定制行程卡：结合数据库中的真实线路节点排出每日上午 / 下午 / 晚上动线，附预算拆解，支持一键复制行程、带方案转定制咨询单；
  - `packing_checklist` 行前打包清单：按目的地气候（高原、海岛、西北温差、山岳徒步、江南水乡等）、天数和季节生成分组清单，可在气泡里直接打勾并保存进度；
  - `tour_list` / `tour_compare` 线路列表与对比卡、`order_draft` / `inquiry_draft` 单据草稿卡、`my_records` 记录卡等。
- **语境追问与站内直达**：每轮回答后给出 2–3 条追问建议，并通过 `pageLink` 带筛选条件跳转到 `/tours?keyword=...`、`/destination/:id` 等页面。
- **语音输入**：输入框麦克风按钮基于浏览器 Web Speech API，实时把中文语音转写到输入框，发送、清空或关闭抽屉时自动停止录音。
- **会话记忆与清空**：同一会话保留上下文，支持一键清空。
- **外部模型配置**：管理员可在页面上配置或切换模型（默认 DeepSeek，兼容 OpenAI 协议），配置写入数据库 `ai_model_config` 热生效，支持连通性测试与恢复默认，读取时 API Key 脱敏不回显；`AiEndpoint` 与 `AiProviderHttpClient` 统一校验模型地址（默认拦截回环与非法地址）；未配置或调用失败时自动降级到本地规则引擎 `local-fallback`。
- **登录态与会话隔离**：流式接口对匿名用户放行，携带有效 Bearer Token 时在异步线程中恢复用户上下文，会话记忆按用户/Servlet 会话归属隔离，工具确认下单 / 提交咨询等写操作会校验登录态。

### SSE 事件契约

| 事件 | 数据 | 说明 |
| --- | --- | --- |
| `status` | `{"step": "正在生成定制行程单"}` | 工具执行阶段的实时进度 |
| `delta` | `{"text": "..."}` | 回答正文的分片文本 |
| `done` | `AiChatResponse` JSON | 完整结果：`sessionId`、`reply`、`mode`、`model`、`toolSteps`、`cards`、`followUps`、`pageLink` |
| `error` | `{"message": "..."}` | 异常或空消息时的安全提示 |

## 其他核心功能

- **首页**：轮播 Banner、当季热门目的地、在售精选线路、服务说明。
- **目的地**：列表搜索、标签筛选、目的地详情（气候温度与出游热度曲线、必玩地标 Top 3、专属咨询入口）。
- **精选线路**：按价格区间和主题标签筛选、线路搜索、线路详情（行程亮点、每日行程、出发日期与人数选择、立即预订）。
- **用户体系**：注册、图形验证码登录、JWT 鉴权、邮箱验证码找回密码、个人资料修改、修改密码。
- **订单与咨询**：下单、模拟支付、取消订单、我的订单；提交行程咨询、查看咨询记录与进度。
- **个人中心**：累计订单 / 消费 / 咨询统计、近 6 个月消费与订单趋势图（SVG 自绘）、订单与咨询列表、本地收藏。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 后端 | Java 17、Spring Boot 4.0.2、Spring AI 2.0.4（OpenAI 兼容协议）、MyBatis、PageHelper、MySQL 8、JJWT 0.12、Spring Mail、Lombok |
| 前端 | Vue 3、Vue Router 4、Axios、markdown-it、DOMPurify、toastify-js、Vue CLI 5 |
| 构建 | Maven、npm |
| 测试 | JUnit 5 + Mockito（后端 23 个测试类、127 项用例）、Node 内置 `node:test`（前端 8 个测试文件、55 项用例） |

## 项目结构

```
GoBeyond/
├── src/                          # 后端源码（Spring Boot）
│   ├── main/java/com/yviang/gobeyond/
│   │   ├── ai/                   # 智能助理：AiAssistantService、AiTravelTools、动态模型工厂、端点防护、会话隔离
│   │   ├── recommend/            # 混合推荐引擎：特征提取、隐式画像、ItemCF、多样性重排、快照刷新
│   │   ├── favorite/             # 收藏服务与离线同步接口
│   │   ├── controller/           # REST 接口
│   │   ├── service/              # 业务层
│   │   ├── mapper/               # MyBatis Mapper
│   │   ├── interceptor/          # JWT 鉴权与管理员边界拦截器
│   │   └── config/               # Web、跨域、静态资源缓存配置
│   └── main/resources/
│       ├── application.yml       # 公共配置（敏感信息走环境变量）
│       ├── mapper/               # MyBatis XML
│       └── static/               # 站点实景图片与版权声明（images/gobeyond/CREDITS.md）
├── src/test/                     # 后端单元测试
├── database/                     # 初始化脚本与幂等增量迁移 SQL
├── docs/screenshots/             # README 截图与多端走查留档（walkthrough-fixes/）
├── CHANGELOG.md                  # 版本更新日志
├── frontend/                     # 前端源码（Vue 3），详见 frontend/README.md
│   ├── src/
│   │   ├── components/AiAssistant.vue   # 旅行助理抽屉
│   │   ├── utils/chatStream.js          # SSE 解析
│   │   ├── utils/aiCards.js             # 卡片归一化与格式化
│   │   ├── utils/markdown.js            # Markdown 安全渲染
│   │   ├── utils/speechInput.js         # 语音转文字
│   │   └── views/                       # 页面
│   └── test/                            # 前端单元测试
├── pom.xml
└── mvnw / mvnw.cmd
```

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.9+（或直接使用项目自带 `./mvnw`）
- Node.js 18+ 与 npm
- MySQL 8.0+

### 1. 初始化数据库

```bash
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS gobeyond DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
mysql -uroot -p gobeyond < database/gobeyond_init.sql
# 按文件名顺序执行增量迁移
for f in database/migrations/*.sql; do mysql -uroot -p gobeyond < "$f"; done
```

### 2. 配置后端

`src/main/resources/application.yml` 中的数据库密码、邮箱授权码已改为环境变量占位符。本地开发可以在 `src/main/resources/` 下新建一个**不提交到 Git** 的 `application-local.yml`（该文件已在 `.gitignore` 中）：

```yaml
spring:
  datasource:
    password: 你的数据库密码
  mail:
    password: 你的邮箱 SMTP 授权码
```

也可以直接设置环境变量 `DB_PASSWORD`、`MAIL_PASSWORD`。

### 3. 启动后端

```bash
./mvnw spring-boot:run
# 或打包后运行
./mvnw clean package
java -jar target/GoBeyond-0.0.1-SNAPSHOT.jar --server.port=8082
```

后端默认监听 `http://localhost:8082`。

### 4. 启动前端

```bash
cd frontend
npm install
npm run serve -- --port 8081
```

打开 <http://localhost:8081/>。开发服务器会把 `/api` 和 `/images` 代理到 `http://localhost:8082`。

### 5. 配置 AI 模型

- 方式一：启动后在页面右下角打开「旅行助理」→ 右上角设置按钮「外部模型配置」，填写服务商、Base URL、API Key 和模型名，保存后立即生效。
- 方式二：直接设置环境变量 `GOBEYOND_AI_API_KEY`（配合 `application.yml` 中的 `gobeyond.ai.*` 默认值）。
- 方式三：写入数据库 `ai_model_config` 表（迁移脚本 `database/migrations/20261227_02_create_ai_model_config.sql` 已建表）。

未配置 Key 或模型调用失败时，助理会自动切换到本地规则引擎，仍可返回线路推荐、定制行程与行前清单。

## API 概览

| 模块 | 主要接口 |
| --- | --- |
| 智能助理 | `POST /api/ai/chat`、`POST /api/ai/chat/stream`、`GET/PUT /api/ai/config`、`POST /api/ai/config/reset`、`POST /api/ai/config/test`、`DELETE /api/ai/sessions/{sessionId}`、`POST /api/ai/actions/confirm-order`、`POST /api/ai/actions/confirm-inquiry` |
| 用户 | `POST /api/users/login`、`POST /api/users/register`、`GET /api/users/captcha`、`GET/PUT /api/users/profile`、`PUT /api/users/password`、`POST /api/users/forgot-password/send-code`、`POST /api/users/forgot-password/reset`、`POST /api/users/logout` |
| 目的地 | `GET /api/destinations`、`GET /api/destinations/{id}`、`GET /api/destinations/search`、`GET /api/destinations/hot`、`GET /api/destinations/{id}/tags` |
| 线路 | `GET /api/tours`、`GET /api/tours/{id}`、`GET /api/tours/destination/{destinationId}`、`GET /api/tours/search`、`GET /api/tours/hot`、`GET /api/tours/recommended`、`GET /api/tours/featured`、`GET /api/tours/{id}/itinerary` |
| 行程 | `GET /api/itineraries/tour/{tourId}` |
| 订单 | `POST /api/orders`、`GET /api/orders/mine`、`GET /api/orders/{id}`、`POST /api/orders/{id}/pay`、`POST /api/orders/{id}/cancel` |
| 咨询 | `POST /api/inquiries`、`GET /api/inquiries/mine`、`GET /api/inquiries/{id}` |
| 个性化推荐 | `GET /api/recommendations/personalized`、`GET /api/recommendations/similar/{tourId}`、`GET /api/recommendations/similar-destinations/{destinationId}`、`POST /api/recommendations/events`、`GET/PUT /api/recommendations/preferences` |
| 收藏 | `GET /api/favorites`、`POST /api/favorites/toggle`、`POST /api/favorites/sync` |
| 标签 / 轮播 | `GET /api/tags`、`GET /api/tags/destinations`、`GET /api/tags/tours`、`GET /api/banners` |

## 测试

```bash
# 后端（在仓库根目录）
./mvnw test

# 前端
cd frontend
node --test test/*.test.mjs
```

## 许可证

MIT License
