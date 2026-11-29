# 筑塔 · BoyaOS

> **28 考研 · 11408（政治 / 英语一 / 数学一 / 408）本地全栈个人备考工作台**
>
> 专为 **北京大学计算机学院（081200 计算机科学与技术学硕）** 备考周期打造的零干扰、数据完全本地化的学习操作系统。融合 Ultradian 神经节律专注、FSRS-4.5 抗遗忘间隔重复、13 个月全周期热力图与原生伴学助手 **BoyaAgent**。

---

## 核心特性

### 1. 今日作战台 (`/`)
- **13 个月全周期战力热力图**：置顶铺满展示 `P0`–`P4` 备考全周期每日活跃度，支持按综合战力或单科（数学一 / 408 / 英语一 / 预热编程 / 政治）筛选。
- **全局 5 阶段自动引擎**：按当前日期自动切换备考阶段（预热抢跑 / 基础筑基 / 暑假强化 / 真题攻坚 / 终极冲刺），支持自定义各阶段起止日期与初试倒计时，内置「缓冲模式」应对突发状态波动。
- **考场生物钟同频课表**：锚定真实考场时段（上午数学、下午 408/预热与英语、晚间 FSRS 抗遗忘与 Brain Dump），右侧提供 75 分钟禅意专注一键直达与每日极简习惯闭环。
- **顶栏实时北京时间**：内置 `Asia/Shanghai` 精准时钟，减少备考期间看手机的频率。

### 2. 专注沉浸室 & 禅意全屏模式 (`/focus`)
- **Ultradian 科学节律**：预设 `75+15`（匹配 3 小时真考场与神经递质周期）、`50+10`（晚间记忆）、`180m`（整卷模考），支持写下一句话核心意图、僵尸计时恢复与当日心流补录。
- **自动进入全屏禅意模式（Zen Focus）**：开始计时即进入深色呼吸感极光全屏界面，配备居中 SVG 环形进度条、巨型等宽数字倒计时与右上角北京时间。
- **纯前端合成白噪音**：基于 Web Audio API 零外链合成 **细雨** / **深度褐噪**，支持实时切换与音量调节。
- **防伪勤奋 3 秒质量结算**：结束时区分「自主输出」与「被动听课/游离」，结算后无缝切换至暖琥珀色 `15:00` 神经恢复休息屏；支持最小化为顶栏呼吸胶囊，随时切回。

### 3. 英语一 FSRS-4.5 词根抗遗忘 (`/vocab`)
- **FSRS-4.5 DSR 算法引擎**：基于稳定性、难度与可提取性动态排期，支持词根家族继承、多例句轮换、语境挖空盲测、交错混排、词卡检索/挂起与批量 JSON 导入。
- **15 秒神经重放（Neural Replay）**：在复习间隙插入极短闭眼巩固提示，提升海马体记忆固化效率。
- **全键盘盲操 + 主动防挂机计时**：脱离鼠标高速刷词，后台自动统计每日真实英语背诵时长（超过 60 秒无操作或切走标签页自动暂停，每 15 秒同步至 PostgreSQL）。

### 4. 长难句三层剥洋葱 (`/sentence`)
- 渐进式拆解英语一真题长难句：`0 原句盲看` → `1 剥离主干骨架` → `2 标出逻辑信号` → `3 从句树 + 精准直译`，同样支持全键盘操作与主动背诵计时。

### 5. 放空随笔 (`/journal`)
- **极简禅意写作画布**：左侧交互式迷你月历（带随笔日期标记点），右侧自动抓取当日真实战绩（自主输出块、听课游离块、FSRS 刷卡数、英语背诵时长、热力等级）。
- 提供 4 枚灵感提示芯片、Emoji 心情/精力快速打标、禅意写作模式与 `Ctrl+S` 快捷保存。
- **严格隐私隔离**：随笔正文永远不会暴露给任何 AI 接口或 Agent 上下文。

### 6. 体检与路线 (`/insights`) & 原生 BoyaAgent (`Alt+A`)
- **周度学习体检**：ECharts 可视化呈现自主输出趋势、学科分布与 FSRS 留存率，支持在线调整 5 阶段路线图。
- **内置 BoyaAgent**：基于 Spring `SseEmitter` 的流式伴学助手，默认对接 `deepseek-v4.1-flash`（兼容所有 OpenAI Chat Completions 协议模型），内置 4 个只读学习状态工具与「人工确认后结构化导入词卡/长难句」卡片；即便不配置 API Key，也支持一键复制结构化上下文 Prompt 粘贴至外部大模型使用。

---

## 技术栈

| 层级 | 技术选型 |
| :--- | :--- |
| **前端** | Vue 3 + TypeScript + Vite 6 + Pinia + Naive UI（深色护眼主题）+ ECharts + Lucide Icons |
| **后端** | Java 17 + Spring Boot 3.3.5 + Maven + MyBatis-Plus 3.5.9 + Flyway |
| **数据库** | Docker PostgreSQL 16 (`postgres:16-alpine`，本地挂载 `./pgdata`，端口 `127.0.0.1:5433`) |
| **AI 协议** | Java 17 `HttpClient` + Spring `SseEmitter`（OpenAI 兼容接口，默认 `deepseek-v4.1-flash`） |

---

## 快速启动（Windows）

### 环境要求
- **Docker Desktop**（用于运行本地 PostgreSQL 16）
- **JDK 17+** & **Maven 3.9+**
- **Node.js 20+** & **pnpm**

### 一键启动 / 停止 / 备份
```bat
:: 一键启动 PostgreSQL (5433) + Spring Boot (8080) + Vite (5173) 并打开浏览器
start.bat

:: 停止本地服务与容器
stop.bat

:: 导出 PostgreSQL 数据库备份至 ./backups/
backup.bat
```

### 手动分步启动
```bash
# 1. 启动 PostgreSQL 16（Flyway 将在后端启动时自动建表并导入初始种子数据）
docker compose up -d

# 2. 启动后端 (http://127.0.0.1:8080)
cd backend
mvn spring-boot:run

# 3. 启动前端 (http://127.0.0.1:5173)
cd frontend
pnpm install
pnpm dev
```

---

## BoyaAgent 配置（可选）

BoyaAgent 默认读取以下环境变量，也可直接在前端右上角 **配置** 面板中填写并持久化：

| 环境变量 | 说明 | 默认值 |
| :--- | :--- | :--- |
| `BOYA_LLM_API_KEY` | 模型 API Key（留空时可使用「一键复制上下文 Prompt」离线协作） | 空 |
| `BOYA_LLM_BASE_URL` | OpenAI 兼容接口地址 | `https://api.deepseek.com/v1` |
| `BOYA_LLM_MODEL` | 模型名称 | `deepseek-v4.1-flash` |

---

## 常用快捷键

| 页面 | 快捷键 | 功能 |
| :--- | :--- | :--- |
| **全局** | `Alt + A` | 打开 / 收起右侧 BoyaAgent 抽屉 |
| **英语 FSRS** | `Space` / `Enter` | 翻面 / 默认「良好」提交 |
| **英语 FSRS** | `1` / `2` / `3` / `4` | 评定：重来 / 困难 / 良好 / 简单 |
| **英语 FSRS** | `R` / `E` / `B` / `T` / `S` | 发音 / 切换例句 / 语境挖空 / 词根树 / 挂起 |
| **长难句剥洋葱** | `Space` / `→` / `←` / `0` | 逐层展开 / 回退 / 回到原句盲看 |
| **长难句剥洋葱** | `1`–`4` / `Enter` / `R` | FSRS 评分 / 快速提交 / 朗读例句 |
| **放空随笔** | `Ctrl + S` | 保存今日随笔并固化战绩 |

---

## 目录结构

```text
.
├── backend/                # Spring Boot 3 + MyBatis-Plus + Flyway 后端
│   └── src/main/resources/db/migration/
│       ├── V1__init_schema.sql
│       ├── V2__seed_data.sql
│       └── V3__add_english_study_seconds.sql
├── frontend/               # Vue 3 + TypeScript + Naive UI 前端
│   └── src/
│       ├── views/          # TodayView / FocusView / VocabView / SentenceView / JournalView / InsightsRoadmapView
│       ├── components/     # ContributionHeatmap / ZenFocusOverlay / AgentDrawer / NeuralReplayOverlay / PhaseEditorModal
│       ├── stores/         # phaseStore / timerStore / englishTimerStore / agentStore
│       └── composables/    # useAmbientSound / useChime / useHotkeys / useSpeech
├── docker-compose.yml      # PostgreSQL 16 (127.0.0.1:5433 -> 5432)
├── start.bat / stop.bat / backup.bat
├── PLAN.md                 # 产品与系统架构设计文档
└── BACKEND_SPEC.md         # 后端接口与数据契约规范
```

---

## 路线图

- **V1（已完成）**：5 阶段自动引擎、13 个月热力图、专注沉浸室 & 禅意全屏模式、FSRS-4.5 英语词根与长难句剥洋葱、全键盘盲操与英语主动计时、放空随笔、周度体检、原生 BoyaAgent。
- **V2（规划中）**：408 知识点 Obsidian 风格关联图谱（数据库 `knowledge_node` / `knowledge_edge` 表已预留）、每日饮食与睡眠体能追踪（`daily_journal.diet_payload` 已预留）。
