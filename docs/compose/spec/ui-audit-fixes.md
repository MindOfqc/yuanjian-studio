---
feature: ui-audit-fixes
status: in-progress
updated: 2026-09-30
branch: fix/ui-audit-fixes
commits: 33f8409..3062ed0
---

# 沅笺 YuanJian Studio 界面与功能走查修复方案

## Report

（交付后填写）

## [S1] Problem

对 `E:\projects\ai-passage-creator` 前后端完整走查后发现：管理端与用户端在权限回环、列表筛选、数据主键、状态文案、管理操作、404/登录回跳、移动端创作过程可见性、本地环境与 SQL 脚本等方面存在多处功能与界面问题，影响可用性、数据正确性与维护成本。本次只记录问题并给出修改方案，确认前不改产品代码。

**走查环境（临时，非交付）**
- 前端 `http://127.0.0.1:5173`，后端 `http://127.0.0.1:8567`
- 账号：`user/user1234`、`admin/admin123`
- 注：会话指定的 `5091` 实为 `qc-student`，已确认改为检测本仓库。

## [S2] Design

### 2.1 问题总表

#### Critical（必须修）

| ID | 域 | 位置 | 问题 | 验收 |
|----|----|------|------|------|
| C1 | 列表筛选 | `ArticleListPage.vue` loadData | 搜索/状态/日期仅过滤当前分页内存数据，`total` 仍是服务端未筛选总数，漏检与计数错误 | 筛选条件传后端；总数反映筛选结果 |
| C2 | 路由权限 | `router/index.ts` | `/profile`、`/article/:taskId` 未 `requiresAuth`，未登录进个人中心/依赖登录接口 | 未登录访问受保护路由跳登录并 `redirect` 回跳 |
| C3 | 删除主键 | `ArticleListPage.vue` 批量/单删 | rowKey 可为 `taskId` 字符串，`Number(taskId)`→NaN；单删 `record.id` 可能 undefined | 按数字 `id` 删除；缺 id 时禁用删除并提示 |
| C4 | 权限回环 | `access.ts` | 已登录非管理员访问 `/admin/*` 跳登录页且报「没有权限」 | 已登录无权限 → 403 或回首页；未登录 → 登录 |
| C5 | 登录回跳 | `request.ts` | 401 拼 `?redirect=${window.location.href}` 未编码，完整 URL 塞进 query 非法 | `encodeURIComponent` + 仅 path；登录后 `redirect` 生效 |

#### Major（应修）

| ID | 域 | 位置 | 问题 | 验收 |
|----|----|------|------|------|
| M1 | 登录回跳 | `UserLoginPage.vue` | 登录成功固定 `replace('/')`，忽略 redirect | 有 redirect 则回原路径 |
| M2 | 创作入口 | `ArticleCreatePage` + 路由 | 未登录显示「配额已用完」而非引导登录 | 未登录 CTA=去登录；登录后回到创作 |
| M3 | 重试保真 | 列表重试 / 详情重新创建 | 仅传 topic，且列表把 `userDescription` 当 style | 携带 style/配图方式；或文案改为「仅同选题」 |
| M4 | SSE 错误恢复 | `ArticleCreatePage` ERROR | 强制回 INPUT，丢标题/大纲/正文进度 | 保留进度与失败阶段，支持查看/局部重试 |
| M5 | 管理端删除 | `UserManagePage` doDelete | 单删无自保护/管理员保护，错误信息丢弃 | 单删禁止删自己；失败展示服务端 message |
| M6 | 管理端加载 | `UserManagePage` fetchData | 无 loading/try-catch | 表格 loading + 错误提示 |
| M7 | 管理端能力 | `UserManagePage` | 仅删除，无改角色/配额/详情（API 已有 updateUser） | 增加角色与配额编辑（最小闭环） |
| M8 | 配额进度 | Create/Statistics | 写死 `/5` | 统一 `DEFAULT_QUOTA` 或后端 max |
| M9 | 导出按钮 | `ArticleDetailPage` | 加载中也可点；文件名未清洗 | 有文章才可导出；复用安全文件名 |
| M10 | 状态文案 | 多页重复 map | 4+ 处 map 不一致；FAILED 显示「等待中」 | 统一 `STATUS_TEXT_MAP` |
| M11 | 死代码 | InputState/CreatingState/CompletedState | 未引用却维护 | 删除或真正接入 |
| M12 | 404 | router | 未知路由白屏（仅头尾） | 404 页 + 回首页 |

#### 本地环境 / 工程（并入修复）

| ID | 域 | 位置 | 问题 | 验收 |
|----|----|------|------|------|
| E1 | SQL | `sql/create_table.sql` | INSERT 残缺、article/agent_log 列重复、缺 taskId 定义 | 脚本可一次建库成功 |
| E2 | 配置 | `application-local.yml` | Redis 密码与本机 Redis 不一致（123456 vs requirepass）；密钥明文入库风险 | 本地能起服；密钥改 env/.example |
| E3 | 构建 | UserManage 分页 | `total` 传成 String 触发 Vue warn | 统一 Number |

#### Minor（文案/交互/一致性/移动端）

| ID | 摘要 |
|----|------|
| m1 | VIP「请稀后重试」→「稍」 |
| m2 | VIP 价签 $ 与 QQ 邮箱注册的货币语义不清 |
| m3 | 未登录购买未带 redirect |
| m4 | FAQ 永远是 +，无 aria-expanded |
| m5 | 首页「最近作品」长度≤6 却像总数；「创作步骤 4」装饰数据 |
| m6 | 首页最近作品错误吞掉，空/错不分 |
| m7 | 首页数据 900ms 人为延迟 |
| m8 | Header admin 判断硬编码 'admin' |
| m9 | 登出失败拼接 undefined message |
| m10 | 移动端导航仅图标无 aria-label |
| m11 | BasicLayout sticky 偏移按页面类硬编码，VIP/Profile 各自写 padding |
| m12 | Profile 空日期统一「尚未开始」文案不当 |
| m13 | Profile 编辑表单无校验（对比注册） |
| m14 | Profile 原生 table 无 caption/scope |
| m15 | 注册验证码 interval 泄漏 |
| m16 | 确认密码改主密码后不重校验 |
| m17 | 多文件参考文档部分失败提示不准 |
| m18 | 「再创作一章」→「一篇」 |
| m19 | 大纲删除要点静默无操作；删章节无确认 |
| m20 | 自定义标题强制主+副标题 |
| m21 | 详情 goBack 无 history 回退 |
| m22 | 统计图空态/加载态缺失；「创作趋势」非时间序列 |
| m23 | Footer mindofqc.me 非链接；死分支 social-link-pending |
| m24 | 详情页不展示 coverImage（列表有） |
| m25 | 移动端创作页隐藏左侧流程，进度不可见 |
| m26 | 用户表列过多（id 英文表头 + 12 列），小屏横向滚动 |
| m27 | 配图方式文案尾随空格（「Nano Banana 」） |
| m28 | 注册仅 QQ 邮箱（若有意可保留，需在 UI 明示） |

### 2.2 修改设计

**原则**：先修正确性与权限回环，再统一文案/常量，再补管理端最小能力与 404；不大改视觉主题（沅笺纸质绿色风格保留）。

#### Phase A — 正确性（C1–C5, E3）

1. **文章列表筛选走后端**  
   - `ArticleQueryRequest` 已有能力则直接传 `topic/title/status/时间`；否则最小扩展查询参数。  
   - 前端 `loadData` 一次请求带齐筛选；`total` 用筛选后 totalRow。  
   - 验收：跨页搜索命中数正确。

2. **路由与登录回环**  
   - `/profile`、`/article/list`、`/create`（写操作）按需 `requiresAuth`。  
   - `access.ts`：已登录且无 admin 权限 → `next('/')` + message，或独立 403；未登录 → `/user/login?redirect=encodeURIComponent(path)`。  
   - `request.ts` 401：`redirect` 只存 `pathname+search` 并 encode。  
   - `UserLoginPage`/`VipPage` 登录成功：`redirect` 白名单（站内 path）后回跳。  
   - 验收：未登录进 `/article/list` → 登录 → 回列表；已登录普通用户进 `/admin/userManage` → 首页/403，绝不进登录页。

3. **删除主键**  
   - 列表 rowKey 固定 `id`；无 id 行删除按钮禁用。  
   - 批量删除只提交 `number[]` ids。  
   - 后端 `deleteUser` 增加「不能删除当前登录账号」与可选「不能删除最后一个管理员」。

4. **配额进度**  
   - 引入 `DEFAULT_QUOTA` 或后端下发 `quotaLimit`；`percent = quota / limit * 100`，limit≤0 时不显示进度条。

5. **分页 total 数字化**  
   - `Number(totalRow)` 再喂 Ant Table。

#### Phase B — 创作流与详情（M3, M4, M9, m21, m24）

1. 重试/重新创建 query：`topic` + `style` + `imageMethods`（序列化），Create 页恢复；或文案降级为「仅沿用选题」。  
2. SSE ERROR：不强制 `currentPhase=INPUT`；展示错误条 + 「继续/查看已生成内容/重新开始」。  
3. 导出：`v-if="article?.status==='COMPLETED'"` + `getSafeFileName`。  
4. `goBack`：`history.length>1 ? back() : replace('/article/list')`。  
5. 详情标题区展示 `coverImage`（若有）。

#### Phase C — 管理端（M5–M7, m26, E3）

1. 单删 popconfirm 文案 + 自删拦截（前后端）。  
2. `fetchData` loading + catch message。  
3. 操作列：编辑角色（user/vip/admin）、调整配额（数字）；使用已有 `updateUser`。  
4. 表头「id」→「ID」；次要列（电话/博客/GitHub）默认可折叠或次级抽屉，减少 1560 宽横滚。  
5. 统计页 chart loading/empty 文案；「创作趋势」改为「创作量对比」或真时间序列（若后端可给）。

#### Phase D — 状态与常量统一（M8, M10, M11）

1. 全站使用 `STATUS_TEXT_MAP`、`STATUS_COLOR`（constants/article）。  
2. 配额 max 常量一处。  
3. 删除未使用 stage 组件，或 Create 真正拆回组件（优先删死代码，降低 5500 行巨型文件维护风险；若拆分则另开任务）。

#### Phase E — 文案/交互/移动端（m1–m28 择要）

按上表 minor 一次清：错别字、redirect、aria、空日期、表单校验、timer 清理、大纲确认、标题副标题可选、移动端创作进度折叠条、coverImage、footer 链接。

**不在本轮**：Stripe 产品定价策略变更、注册邮箱类型放开（除非你确认要放开）、后端 AI 生成质量、视觉大改版。

### 2.3 测试边界

- 前端：`npm run type-check`、关键路径手测（登录回跳、列表筛选跨页、删除 id、管理自删、404、移动 390）。  
- 后端：删除自保护、查询参数筛选；无 UI 自动化时以手测清单为准。  
- 不跑完整 AI 创作长链路作为验收门闩（成本高）；错误恢复用模拟 SSE/失败态验证。

## [S3] Out of Scope

- 重新设计品牌视觉/主题色  
- 支付渠道与定价策略  
- 新管理端模块（内容审核、财务报表）  
- Go/Python 后端目录  
- `qc-student` 项目

## Tasks

- [ ] T1: 修复列表筛选服务端化与 total（covers: C1）— acceptance: 关键字/状态/日期跨页筛选结果与「共 N 篇」一致  
- [ ] T2: 路由 requiresAuth + 401/403/登录 redirect 回环（covers: C2,C4,C5,M1,M2,m3）— acceptance: 深链登录回跳；无权限不进登录页；未登录创作 CTA 正确  
- [ ] T3: 删除主键与自删保护（covers: C3,M5）— acceptance: 批量/单删只用数字 id；不能删自己  
- [ ] T4: 配额进度与分页 total 类型（covers: M8,E3）— acceptance: quota=20 进度不超 100%；无 Vue total 警告  
- [ ] T5: 创作错误恢复 + 重试参数 + 详情导出/返回/封面（covers: M3,M4,M9,m21,m24）— acceptance: 失败不丢进度可重试；导出文件名安全；详情有封面  
- [ ] T6: 管理端 loading/错误/角色配额编辑（covers: M6,M7,m26）— acceptance: 可改角色与配额；表加载有态  
- [ ] T7: 状态文案与死代码统一（covers: M10,M11）— acceptance: 全站状态文案一致；未用组件移除或接入  
- [ ] T8: 404 页面（covers: M12）— acceptance: 未知路由显示 404 与返回入口  
- [ ] T9: 文案与交互 minor 清理（covers: m1,m4–m20,m22,m23,m25,m27）— acceptance: 清单项逐条验证  
- [ ] T10: 本地 SQL/配置工程修复（covers: E1,E2）— acceptance: `create_table.sql` 可干净建库；本地 Redis 配置说明/可启动（不提交密钥）  
- [ ] T11: type-check + 手测清单回归（depends: T1–T10）— acceptance: type-check 通过；Critical/Major 手测通过  

