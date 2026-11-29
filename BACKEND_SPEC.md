# 筑塔 · BoyaOS —— 后端架构、PostgreSQL 表契约与数据流转规范

> 本文档为 [PLAN.md](./PLAN.md) 的后端与数据库工程细化规范，约定 **Java 17 + Spring Boot 3.3.x + MyBatis-Plus + Flyway + Docker PostgreSQL 16** 的分层结构、精确表字段、`JSONB` 契约、5 条核心数据流转链路及 REST API 清单。

---

## 1. 后端分层架构（`com.kaoyan.boya`）

```text
backend/src/main/java/com/kaoyan/boya/
├── config/
│   ├── CorsConfig.java                  # 允许本地 Vite (5173) 跨域调试
│   ├── MyBatisPlusConfig.java           # 分页与通用映射配置
│   └── PgJsonbTypeHandler.java          # 封装 PGobject("jsonb")，支持 JSONB 读写无缝映射
├── common/
│   ├── ApiResponse.java                 # 统一响应包装 { code, message, data, timestamp }
│   └── BusinessException.java           # 统一业务异常与全局异常处理器
├── domain/
│   ├── entity/                          # 对应 10 张表的 MyBatis-Plus @TableName 实体
│   ├── dto/                             # 请求与响应 DTO（优先使用 Java 17 record）
│   └── enums/                           # PhaseCode, SubjectType, FocusQuality, CardDomain, CardState, MasteryStatus
├── mapper/                              # MyBatis-Plus BaseMapper 接口
├── service/
│   ├── PhaseSettingService.java         # 全局设置 + 五阶段自动日期判定 + 节点修改/手动覆盖
│   ├── FocusHeatmapService.java         # Ultradian 专注生命周期 + 质检 + 热力图/周度体检聚合
│   ├── HabitService.java                # 每日习惯打卡 + 神经重放次数 + Brain Dump 状态
│   ├── JournalService.java              # 每日放空随笔 + 保存时自动固化当日战绩快照
│   ├── FsrsEngineService.java           # FSRS (DSR) 核心算法 + 缓冲防雪崩队列 + 多例句索引 + 挂起
│   ├── ImportService.java               # 批量 JSON 导入（词根家族 / 多例句词汇 / 长难句）
│   ├── AgentContextService.java         # 全周期 Agent 上下文聚合（含隐私隔离与非阻塞契约）
│   ├── AgentChatService.java            # 对话编排（组装上下文 + 调用模型 API）
│   └── KnowledgeGraphService.java       # [V2 启用] 408 Obsidian 知识图谱状态切换与跨科邻接查询
└── controller/                          # 严格保持薄控制器，仅做校验与转发
```

---

## 2. PostgreSQL 10 张核心表精确字段与 JSONB 契约

> 容器运行参数：Docker Compose `name: kaoyan-os`，镜像 `postgres:16-alpine`，宿主机端口 `127.0.0.1:5433:5432`，数据库 `kaoyan_os`。Flyway 迁移目录 `classpath:db/migration`（`V1__init_schema.sql`、`V2__seed_phases_and_english_v1.sql`）。

### 2.1 全局配置与五阶段引擎

#### ① `app_setting`（全局唯一配置表，固定单行 `id = 1`）
| 字段名 | 类型与约束 | 默认值 / 说明 |
| :--- | :--- | :--- |
| `id` | `BIGINT PRIMARY KEY` | 固定 `1` |
| `target_school` | `VARCHAR(128) NOT NULL` | `'北京大学计算机学院（081200 · 11408）'` |
| `exam_date` | `DATE NOT NULL` | `'2027-12-18'`（支持界面随时校准） |
| `buffer_mode` | `BOOLEAN NOT NULL DEFAULT FALSE` | 期末/缓冲模式开关（防 FSRS 雪崩） |
| `daily_new_limit` | `INT NOT NULL DEFAULT 15` | 正常模式下每日新卡投放上限 |
| `buffer_review_cap` | `INT NOT NULL DEFAULT 25` | 缓冲模式下每日保底高危复习卡上限 |
| `heatmap_theme` | `VARCHAR(24) NOT NULL DEFAULT 'JADE'` | `'JADE'` / `'AMBER'` / `'GREEN'` |
| `updated_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 最近修改时间 |

#### ② `study_phase_config`（五阶段状态机配置表）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 自增主键 |
| `phase_code` | `VARCHAR(32) NOT NULL UNIQUE` | `PHASE_0` ~ `PHASE_4` |
| `phase_name` | `VARCHAR(64) NOT NULL` | 阶段名称 |
| `sort_order` | `INT NOT NULL` | `0..4` |
| `start_date` | `DATE NOT NULL` | 阶段开始日期（支持在线修改） |
| `end_date` | `DATE NOT NULL` | 阶段结束日期（支持在线修改） |
| `target_retention` | `DOUBLE PRECISION NOT NULL DEFAULT 0.90` | FSRS 目标留存率（Phase 4 默认 `0.93`） |
| `focus_minutes` | `INT NOT NULL DEFAULT 75` | 默认科学专注块时长（分钟） |
| `break_minutes` | `INT NOT NULL DEFAULT 15` | 默认离线恢复时长（分钟） |
| `is_manual_active` | `BOOLEAN NOT NULL DEFAULT FALSE` | 若某阶段为 `true`，覆盖日期自动判定 |
| `schedule_template` | `JSONB NOT NULL` | 当日考场生物钟课表（见下方契约） |
| `enabled_modules` | `JSONB NOT NULL` | 控制前端模块显隐，如 `["heatmap","vocab","sentence","journal"]` |
| `default_checklist` | `JSONB NOT NULL` | 该阶段每日习惯勾选模板 |
| `updated_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 更新时间 |

`schedule_template` JSONB 示例：
```json
[
  { "slot": "MORNING", "timeRange": "08:30-11:30", "subject": "MATH", "title": "数学一（纸笔推演 · 2个75+15周期）", "abMode": false },
  { "slot": "AFTERNOON", "timeRange": "14:00-17:00", "subject": "CS408_AND_ENGLISH", "title": "408王道一轮 + 穿插英语阅读", "abMode": false },
  { "slot": "EVENING", "timeRange": "19:00-21:45", "subject": "ENGLISH_AND_REVIEW", "title": "英语FSRS抗遗忘 + Brain Dump + 随笔", "politicsFrom": "2027-08-01" }
]
```

---

### 2.2 专注记录、习惯与全周期热力图

#### ③ `focus_session_log`（专注块质量流水表 —— 热力图核心数据源）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 主键 |
| `study_date` | `DATE NOT NULL` | 所属学习日期（建索引 `idx_focus_date_subject`） |
| `phase_code` | `VARCHAR(32) NOT NULL` | 记录时的阶段编码 |
| `subject` | `VARCHAR(24) NOT NULL` | `MATH` / `CS408` / `ENGLISH` / `POLITICS` / `PREHEAT` |
| `duration_minutes` | `INT NOT NULL` | 计划或实际有效分钟数（默认 `75`） |
| `quality_mode` | `VARCHAR(24)` | `DEEP_OUTPUT`（高强度自主做题/输出） / `PASSIVE_WATCH`（纯听课/游离） |
| `rest_completed` | `BOOLEAN NOT NULL DEFAULT FALSE` | 是否严格完成后续离线恢复 |
| `is_backfill` | `BOOLEAN NOT NULL DEFAULT FALSE` | 是否为“当日心流补录” |
| `status` | `VARCHAR(24) NOT NULL DEFAULT 'RUNNING'` | `RUNNING` / `COMPLETED` / `ABANDONED` |
| `started_at` | `TIMESTAMPTZ NOT NULL` | 开始时间戳（用于前端抗锁屏校准） |
| `completed_at` | `TIMESTAMPTZ` | 完成时间 |

#### ④ `daily_habit_log`（每日习惯闭环表 —— 遵循凌晨 04:00 学习日界线）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 主键 |
| `study_date` | `DATE NOT NULL UNIQUE` | 学习日唯一（`now.minusHours(4).toLocalDate()`） |
| `phase_code` | `VARCHAR(32) NOT NULL` | 阶段编码 |
| `checklist_json` | `JSONB NOT NULL DEFAULT '[]'::jsonb` | `[{"key":"math_am","label":"...","done":true}]` |
| `neural_replay_count` | `INT NOT NULL DEFAULT 0` | 当日完成的 15 秒神经重放次数 |
| `brain_dump_done` | `BOOLEAN NOT NULL DEFAULT FALSE` | 睡前 3 分钟白纸闭卷回忆是否完成 |
| `updated_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 更新时间 *(注：热力等级由实时聚合计算，不存冗余缓存)* |

---

### 2.3 每日放空随笔与后续饮食健康

#### ⑤ `daily_journal`（随笔日志与当日战绩快照表）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 主键 |
| `entry_date` | `DATE NOT NULL UNIQUE` | 日记日期唯一 |
| `title` | `VARCHAR(128) NOT NULL DEFAULT ''` | 可选标题 |
| `content` | `TEXT NOT NULL DEFAULT ''` | 自由放空随笔正文（**默认对 Agent 隐私隔离**） |
| `mood_score` | `SMALLINT` | 可选心情评分 `1..5` |
| `energy_score` | `SMALLINT` | 可选精力评分 `1..5` |
| `study_snapshot` | `JSONB NOT NULL DEFAULT '{}'::jsonb` | 保存随笔时自动固化的当日战绩快照（见下方契约） |
| `diet_payload` | `JSONB NOT NULL DEFAULT '{}'::jsonb` | **V2 预留**：三餐结构标签、饮水、午休与睡眠时长、运动 |
| `updated_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 更新时间 |

`study_snapshot` JSONB 示例：
```json
{
  "deepBlocks": 3,
  "passiveBlocks": 1,
  "subjects": { "MATH": 2, "ENGLISH": 1, "PREHEAT": 1 },
  "fsrsReviewed": 32,
  "recallRate": 0.91,
  "neuralReplays": 3,
  "brainDumpDone": true,
  "heatmapLevel": 4
}
```

---

### 2.4 英语一防遗忘引擎（FSRS + 词根网 + 多例句 + 长难句）

#### ⑥ `root_family`（词根家族表）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 主键 |
| `root_text` | `VARCHAR(64) NOT NULL UNIQUE` | 如 `scribe / script` |
| `core_meaning` | `VARCHAR(128) NOT NULL` | 核心意象，如 `写、刻画` |
| `logic_note` | `TEXT NOT NULL` | 词根派生记忆逻辑说明 |
| `created_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 创建时间 |

#### ⑦ `fsrs_card`（统一 FSRS 记忆卡片表）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 主键 |
| `domain` | `VARCHAR(32) NOT NULL` | `EN_VOCAB` / `EN_SENTENCE` / `CS408_CONCEPT` |
| `subject_tag` | `VARCHAR(64) NOT NULL` | 如 `CORE_POLYSEMY` / `LONG_SENTENCE` / `OS` |
| `root_family_id` | `BIGINT REFERENCES root_family(id) ON DELETE SET NULL` | 所属词根家族（可空） |
| `priority` | `SMALLINT NOT NULL DEFAULT 0` | 优先级权重（`10=顽固词/真题高频熟词僻义` 优先出列） |
| `suspended` | `BOOLEAN NOT NULL DEFAULT FALSE` | 一键永久挂起（支持检索恢复） |
| `front_payload` | `JSONB NOT NULL` | 正面展示载荷（支持 `examples[]` 多例句轮换） |
| `back_payload` | `JSONB NOT NULL` | 背面解析载荷（释义/熟词僻义警示/长难句剥洋葱结构） |
| `difficulty` | `DOUBLE PRECISION NOT NULL DEFAULT 5.0` | FSRS 难度 $D \in [1, 10]$ |
| `stability` | `DOUBLE PRECISION NOT NULL DEFAULT 0.0` | FSRS 稳定性 $S$（天） |
| `reps` | `INT NOT NULL DEFAULT 0` | 累计复习次数（同时用于计算 `reps % examples.length`） |
| `lapses` | `INT NOT NULL DEFAULT 0` | 遗忘（按 Again）次数，用于识别高频顽固词 |
| `state` | `VARCHAR(24) NOT NULL DEFAULT 'NEW'` | `NEW` / `LEARNING` / `REVIEW` / `RELEARNING` |
| `due_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 下次到期时间 |
| `last_review_at` | `TIMESTAMPTZ` | 上次复习时间 |
| `created_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 创建时间 |

`EN_VOCAB` 载荷契约示例：
```json
// front_payload
{
  "word": "address",
  "phonetic": "/əˈdres/",
  "examples": [
    { "en": "The committee failed to address the root cause of inflation.", "highlight": "address", "source": "真题语境 A" },
    { "en": "New policies must address the growing disparity in access.", "highlight": "address", "source": "真题语境 B" }
  ]
}
// back_payload
{
  "contextMeaning": "处理；设法解决；探讨（英一最高频考法）",
  "polysemyWarning": "考研极少考“地址”，90% 考“处理/解决”或“向……发表演说”",
  "rootBreakdown": "ad-(朝向) + dress(拉直/引导) → 把问题朝向正面拉直 → 处理解决",
  "memoryHook": "面对问题不绕道，正面拉直去解决",
  "collocations": ["address an issue", "address concerns"]
}
```

`EN_SENTENCE` 载荷契约示例：
```json
// front_payload
{ "sentence": "Far from being a sign of weakness, the willingness to revise one's stance reflects intellectual rigor.", "source": "真题风格长难句" }
// back_payload
{
  "mainSpans": [[36, 98]],
  "logicSignals": ["Far from"],
  "clauses": [
    { "type": "介词短语让步前置", "text": "Far from being a sign of weakness", "role": "否定预设，引出真实态度" },
    { "type": "不定式作定语", "text": "to revise one's stance", "role": "修饰主语 willingness" }
  ],
  "translation": "愿意修正自己的立场绝非软弱的表现，反而体现了严谨的治学态度。"
}
```

#### ⑧ `fsrs_review_log`（FSRS 复习日志表）
| 字段名 | 类型与约束 | 说明 |
| :--- | :--- | :--- |
| `id` | `BIGSERIAL PRIMARY KEY` | 主键 |
| `card_id` | `BIGINT NOT NULL REFERENCES fsrs_card(id) ON DELETE CASCADE` | 关联卡片 |
| `rating` | `SMALLINT NOT NULL` | `1=Again` / `2=Hard` / `3=Good` / `4=Easy` |
| `elapsed_days` | `DOUBLE PRECISION NOT NULL DEFAULT 0` | 距上次复习实际天数 |
| `scheduled_days` | `DOUBLE PRECISION NOT NULL DEFAULT 0` | 本次计算出的下次间隔天数 |
| `state_before` | `VARCHAR(24) NOT NULL` | 复习前状态 |
| `state_after` | `VARCHAR(24) NOT NULL` | 复习后状态 |
| `session_mode` | `VARCHAR(24) NOT NULL DEFAULT 'NORMAL'` | `NORMAL` / `INTERLEAVED` / `BUFFER` |
| `reviewed_at` | `TIMESTAMPTZ NOT NULL DEFAULT NOW()` | 复习时间（建全局时间索引 `idx_fsrs_review_log_time` 供热力图与留存率统计） |

---

### 2.5 未来 408 Obsidian 知识图谱（V1 建好表结构与 Agent 接口骨架）

#### ⑨ `knowledge_node` & ⑩ `knowledge_edge`
- `knowledge_node`：`id`, `subject` (`DS`/`CO`/`OS`/`CN`), `node_code` UNIQUE, `title`, `mastery_status` (`NOT_STARTED`/`LEARNING`/`COMPLETED`), `summary_tags` JSONB, `pos_x`, `pos_y`, `updated_at`。
- `knowledge_edge`：`id`, `source_node_id` FK, `target_node_id` FK, `relation_type` (`PREREQUISITE`/`SHARED_MECHANISM`/`ANALOGY`/`EXTENDS`), `description`。

---

## 3. 五条核心端到端数据流转链路

### 流转 A：专注计时 → 僵尸块自愈 → 防伪质检 → 热力图实时聚合
1. 全系统统一以**凌晨 04:00 为学习日界线**（`00:00–03:59` 归入前一学习日）。前端点选科目开始专注 → `POST /api/focus/start` 写入 `RUNNING` 状态及后端 `started_at`；页面刷新/重启时自动检查是否存在遗留 `RUNNING` 僵尸记录并提示结算或作废。
2. 前端倒计时以 `Date.now() - startedAt` 为准，避免浏览器切后台或锁屏节流。
3. 专注结束时弹出 **3 秒质量二选一**（`DEEP_OUTPUT` / `PASSIVE_WATCH`）及是否完成休息，调 `POST /api/focus/{id}/complete` 落库。
4. 若看纸质书投入忘开计时，可走 `POST /api/focus/backfill`（严格限制仅允许补录当前学习日）。
5. 前端刷新 13 个月热力图时，后端直接基于 `focus_session_log`、`fsrs_review_log` 与 `daily_habit_log` 实时聚合各日等级 `0..4`（耗时 <5ms，杜绝脏缓存）：**只有 `DEEP_OUTPUT` + 完成恢复/习惯达标才可点亮最高阶 Lv.4；纯被动听课封顶 Lv.2**。

### 流转 B：五阶段自动判定 & 在线节点编辑
1. `GET /api/phases/current` 优先检查是否存在 `is_manual_active = true` 的阶段；若无，则用当前系统日期匹配 `[start_date, end_date]` 返回对应阶段及 `exam_date` 倒计时。
2. 用户在前端修改初试日期或各阶段时间窗后，通过 `PUT /api/settings` / `PUT /api/phases/{code}` 落库，前端 `phaseStore` 实时刷新考场时刻表与板块显隐。

### 流转 C：FSRS 调度 + 多例句轮换 + 缓冲防雪崩
1. `GET /api/cards/due?domain=EN_VOCAB` 检查 `app_setting.buffer_mode`：
   - **缓冲开启**：停发 `NEW` 卡，按逾期程度与 `lapses` 降序只取 Top 25 高危复习卡。
   - **正常模式**：返回所有 `due_at <= now()` 到期卡 + 今日剩余配额内的新卡（新卡按 `priority DESC, id ASC` 排序，确保顽固词优先；支持 `interleaved=true` 跨词根打散）。
2. 前端按 `card.reps % examples.length` 轮换展示不同真题语境例句。
3. 用户按 `1/2/3/4` 提交 `POST /api/cards/{id}/review`，后端读取当前阶段 `target_retention` 执行 FSRS DSR 状态更新，写入 `fsrs_review_log`；按 `S` 键调用 `POST /api/cards/{id}/suspend` 挂起或从检索面板一键恢复。

### 流转 D：每日随笔自动抓拍与手动刷新战绩快照
1. 打开随笔页面 `GET /api/journal/{date}`：后端实时聚合当日 `focus_session_log`、`fsrs_review_log` 与 `daily_habit_log` 生成战绩条。
2. 点击保存 `PUT /api/journal/{date}`：将正文、评分连同此刻的真实 `study_snapshot` 固化进 `daily_journal`；若写完随笔后当晚又补刷了一轮 FSRS，可随时点击「同步最新战绩」刷新快照。

### 流转 E：右侧 Agent 伴读抽屉双轨数据流（非阻塞 & 隐私隔离）
1. 用户点击页面上的 `✦` 或按 `Alt+A` 呼出右侧抽屉，携带当前屏幕焦点（某词汇卡 / 某长难句 / V2 某图谱节点；**随笔正文默认不自动携带**）。
2. **双轨交互**：若未配置大模型 Key/代理，可点击顶部「一键复制上下文 Prompt」直接复制 `GET /api/agent/study-context` 组装文本交给外部 AI；若已配置，则走 `POST /api/agent/chat` 直连对话。后端强注入 `neverRefuseOutOfStage = true` 策略（优先关联已学滚动复习，超前问题照常完整解答不拒答）。
3. 若 Agent 返回了新造例句或长难句拆解卡片，用户点击「一键写入词库」或粘贴 JSON 即可直接调用 `POST /api/import/**` 落盘 PostgreSQL。

---

## 4. 完整 REST API 接口清单

| 分组 | 接口 | 说明 |
| :--- | :--- | :--- |
| **全局与阶段** | `GET / PUT /api/settings` | 读写初试日期、缓冲模式、新词上限、热力图色板 |
| | `GET /api/phases` · `GET /api/phases/current` | 获取全 5 阶段列表 / 获取当前生效阶段（含倒计时） |
| | `PUT /api/phases/{code}` | 在线修改阶段起止日期、专注时长、目标留存率 |
| | `POST /api/phases/override/{code}` · `POST /api/phases/auto` | 手动切换阶段 / 恢复日期自动判定 |
| **专注与热力图** | `GET /api/focus/running` · `POST /api/focus/start` | 查询未结束僵尸块 / 开始专注块（落库时间戳） |
| | `POST /api/focus/{id}/complete` · `POST /api/focus/{id}/abandon` | 完成并提交质量自评 / 中途放弃标记 |
| | `POST /api/focus/backfill` | 限当前学习日（04:00 界线）心流补录 |
| | `GET /api/heatmap?subject=ALL&from=...&to=...` | 获取 13 个月实时聚合热力矩阵（支持按单科过滤） |
| | `GET /api/insights/weekly` | 周度科研体检数据（四科占比、FSRS 首次通过率、精力趋势） |
| **习惯与随笔** | `GET /api/habits/today` · `POST /api/habits/today/toggle` | 获取当日习惯闭环 / 勾选完成项与 Brain Dump |
| | `POST /api/habits/today/neural-replay` | 累加当日 15 秒神经重放完成次数 |
| | `GET / PUT /api/journal/{date}` · `POST /api/journal/{date}/sync-snapshot` | 读写某日随笔 / 刷新当日最新战绩快照 |
| | `GET /api/journal/calendar` | 按月拉取写作与心情标记 |
| **英语 FSRS & 导入** | `GET /api/cards/due` · `GET /api/cards/search` | 拉取待复习队列（按 priority 与缓冲策略）/ 检索含已挂起词 |
| | `POST /api/cards/{id}/review` · `POST /api/cards/{id}/suspend` | 提交 1–4 评分更新 DSR / 切换挂起与恢复状态 |
| | `GET /api/roots` · `GET /api/roots/{id}/cards` | 浏览词根家族继承树 |
| | `POST /api/import/vocab-pack` · `POST /api/import/sentences` | AI 零笔记批量导入词根、多例句词汇与长难句 |
| **Agent 与保险箱** | `GET /api/agent/study-context` · `POST /api/agent/chat` | 获取学习上下文快照 / 右侧伴读对话编排 |
| | `GET /api/export/snapshot` | 一键导出全量 JSON 数据快照 |
