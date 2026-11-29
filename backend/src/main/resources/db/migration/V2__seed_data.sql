-- V2: 初始化全局设置、五阶段状态机默认配置与英语一首批高价值词根/多例句/长难句库

INSERT INTO app_setting (
    id, target_school, exam_date, buffer_mode, daily_new_limit, buffer_review_cap,
    heatmap_theme, llm_base_url, llm_model, llm_proxy_host, llm_proxy_port
) VALUES (
    1,
    '北京大学计算机学院（081200 · 11408）',
    '2027-12-18',
    FALSE,
    15,
    25,
    'JADE',
    'https://api.deepseek.com/v1',
    'deepseek-v4.1-flash',
    '',
    0
);

INSERT INTO study_phase_config (
    phase_code, phase_name, sort_order, start_date, end_date,
    target_retention, focus_minutes, break_minutes, description,
    schedule_template, enabled_modules, default_checklist, is_manual_active
) VALUES
(
    'PHASE_0', '预热抢跑期', 0, '2026-11-28', '2027-01-31',
    0.90, 75, 15,
    '抢跑高数基础 + 筑牢英语词汇与长难句底子，兼顾期末考与作息驯化。',
    '[
      {"slot":"MORNING","timeRange":"08:30-11:30","subject":"MATH","title":"数学一 · 张宇高数基础（2×75+15 周期）","abMode":false},
      {"slot":"AFTERNOON","timeRange":"14:00-17:00","subject":"PREHEAT_AND_ENGLISH","title":"专业预热 / 期末备考 + 穿插英语长难句精拆","abMode":false},
      {"slot":"EVENING","timeRange":"19:00-21:45","subject":"ENGLISH","title":"英语一词根 FSRS 抗遗忘 + 3 分钟 Brain Dump + 每日随笔","abMode":false}
    ]'::jsonb,
    '["heatmap","vocab","sentence","journal","insights","agent"]'::jsonb,
    '[
      {"key":"math_am","label":"上午数学专注块（纸笔做题，非纯看课）"},
      {"key":"pm_block","label":"下午专业预热 / 期末专注块完成"},
      {"key":"en_fsrs","label":"英语 FSRS 到期词清空 + 2 句长难句"},
      {"key":"brain_dump","label":"睡前 3 分钟白纸闭卷回忆（Brain Dump）"},
      {"key":"journal_done","label":"写下今日放空随笔"}
    ]'::jsonb,
    FALSE
),
(
    'PHASE_1', '一轮深基期', 1, '2027-02-01', '2027-05-31',
    0.90, 75, 15,
    '大三下核心深基：数一线代概率 + 高数强化起步；408 王道一轮 + 英语精读；解锁 408 知识图谱。',
    '[
      {"slot":"MORNING","timeRange":"08:30-11:30","subject":"MATH","title":"数学一（线代/概率基础 → 4 月高数强化）","abMode":false},
      {"slot":"AFTERNOON","timeRange":"14:00-17:00","subject":"CS408_AND_ENGLISH","title":"408 王道一轮（DS→CO→OS→CN）+ 穿插英语阅读精析","abMode":false},
      {"slot":"EVENING","timeRange":"19:00-21:45","subject":"ENGLISH_AND_CS408","title":"英语 + 408 概念 FSRS 交错巩固 + Brain Dump + 随笔","abMode":false}
    ]'::jsonb,
    '["heatmap","vocab","sentence","journal","insights","agent","cs408_graph"]'::jsonb,
    '[
      {"key":"math_am","label":"上午数学一 2 个 75m 专注块（纸笔推演）"},
      {"key":"cs408_pm","label":"下午 408 王道一轮推进 + 穿插英语阅读"},
      {"key":"en_fsrs","label":"英语 + 408 FSRS 到期卡片清空"},
      {"key":"brain_dump","label":"睡前 3 分钟白纸闭卷回忆（Brain Dump）"},
      {"key":"journal_done","label":"完成今日随笔与精力复盘"}
    ]'::jsonb,
    FALSE
),
(
    'PHASE_2', '暑期强化期', 2, '2027-06-01', '2027-08-31',
    0.90, 75, 15,
    '全科黄金强化期：数一专题攻坚 + 408 跨学科联动；8 月起晚间自动激活政治槽位。',
    '[
      {"slot":"MORNING","timeRange":"08:30-11:30","subject":"MATH","title":"数学一全科强化 + 错题专题二刷（2×75+15 周期）","abMode":false},
      {"slot":"AFTERNOON","timeRange":"14:00-17:00","subject":"CS408_AND_ENGLISH","title":"408 综合大题攻坚 + 穿插近十年英语一阅读","abMode":false},
      {"slot":"EVENING","timeRange":"19:00-21:45","subject":"ENGLISH_AND_POLITICS","title":"双科交错 FSRS + 政治（8月起激活）+ Brain Dump + 随笔","abMode":false}
    ]'::jsonb,
    '["heatmap","vocab","sentence","journal","insights","agent","cs408_graph"]'::jsonb,
    '[
      {"key":"math_am","label":"上午数学一高强度刷题（错题归因）"},
      {"key":"cs408_pm","label":"下午 408 大题实战 + 英语近十年真题"},
      {"key":"interleaved_fsrs","label":"跨学科交错 FSRS 抽背完成"},
      {"key":"politics_pm","label":"晚间政治听课/1000 题（8月起必勾）"},
      {"key":"brain_dump","label":"睡前白纸 Brain Dump + 随笔"}
    ]'::jsonb,
    FALSE
),
(
    'PHASE_3', '真题高分突破期', 3, '2027-09-01', '2027-10-31',
    0.91, 90, 15,
    '紧贴北大 390+ 锚定线：上午数一 3h 真题；下午开启 AB 日 3h 整块轮换（408 / 英一）。',
    '[
      {"slot":"MORNING","timeRange":"08:30-11:30","subject":"MATH","title":"数学一近 20 年真题全真限时模考（3h 连战）","abMode":false},
      {"slot":"AFTERNOON","timeRange":"14:00-17:00","subject":"CS408_AND_ENGLISH","title":"AB 日考场轮换：A日 408 整卷 3h / B日 英一全卷+408 复盘","abMode":true},
      {"slot":"EVENING","timeRange":"19:00-21:45","subject":"POLITICS_AND_REVIEW","title":"真题漏洞补齐 + 政治二刷 + 作文积木 + 随笔","abMode":false}
    ]'::jsonb,
    '["heatmap","vocab","sentence","journal","insights","agent","cs408_graph","pku_target"]'::jsonb,
    '[
      {"key":"math_mock","label":"上午数一真题计时与错因定位"},
      {"key":"ab_afternoon","label":"下午按 AB 日完成 408/英一 全真节奏"},
      {"key":"fsrs_clear","label":"晚间 FSRS 高危卡片清空"},
      {"key":"politics_pm","label":"政治选择题二刷推进"},
      {"key":"brain_dump","label":"睡前 Brain Dump + 随笔"}
    ]'::jsonb,
    FALSE
),
(
    'PHASE_4', '冲刺保稳期', 4, '2027-11-01', '2027-12-20',
    0.93, 75, 15,
    '冲刺降噪与记忆拉紧：FSRS 留存率自动拉升至 0.93，考前高频滚动背诵与模拟配速。',
    '[
      {"slot":"MORNING","timeRange":"08:30-11:30","subject":"MATH","title":"数一模拟卷手感保持（周末穿插政治整卷）","abMode":false},
      {"slot":"AFTERNOON","timeRange":"14:00-17:00","subject":"CS408_AND_ENGLISH","title":"408 模拟控时 + 英一留存真题与作文默写","abMode":true},
      {"slot":"EVENING","timeRange":"19:00-22:00","subject":"POLITICS_AND_REVIEW","title":"408/英一 0.93 滚动抽背 + 肖四主观题 + 放空减压随笔","abMode":false}
    ]'::jsonb,
    '["heatmap","vocab","sentence","journal","insights","agent","cs408_graph","pku_target"]'::jsonb,
    '[
      {"key":"am_sprint","label":"上午数一/政治模考与错题回归"},
      {"key":"pm_sprint","label":"下午 408 控时 + 英语作文定时默写"},
      {"key":"fsrs_93","label":"FSRS 0.93 高留存队列清零"},
      {"key":"xiaosi_mem","label":"政治肖四核心背诵与时政推进"},
      {"key":"journal_calm","label":"睡前放空随笔稳心态"}
    ]'::jsonb,
    FALSE
);

-- 10 个高复用考研核心词根家族
INSERT INTO root_family (id, root_text, core_meaning, logic_note) VALUES
(1, 'scribe / script', '写、刻画、记录', '利用不同前缀决定“往哪写/怎么写”：sub-(下面签=订阅/赞同)，pre-(提前写=开处方/规定)，a-(写给=归因于)，pro-(写出来禁令=禁止)，circum-(绕着画线=限制)'),
(2, 'spect / spic', '看、观察', 'pro-(向前看=前景/勘探)，retro-(向后看=回顾)，intro-(向内看=内省)，circum-(环顾四周=慎重的)，con-(共同看清楚=明显的)'),
(3, 'mit / miss', '送、放出、派遣', 'sub-(放到下面=屈服/提交)，com-(一起放出去=承诺/犯错)，e-(向外放=发射/散发)，o-(从旁边放过=忽略)，trans-(跨过去送=传播/传导)'),
(4, 'duc / duct', '引导、带来', 'in-(引入=诱导/归纳)，de-(向下引=演绎/扣除)，con-(共同引导=传导/行为)，re-(向回引=减少)，pro-(向前引=生产)'),
(5, 'tract', '拉、拽、抽', 'ex-(向外拉=提取/摘要)，abs-(从…抽离=抽象的/摘要)，de-(向下拉=减损/贬低)，re-(向回拉=撤回/缩回)，pro-(向前拉长=拖延)'),
(6, 'press', '压、按', 'sup-(向下压=镇压/抑制)，com-(一起压=压缩)，de-(向下压=使沮丧/萧条)，op-(对着压=压迫)，im-(往里压=给…深刻印象)'),
(7, 'ject', '投、掷、扔', 'ob-(对着扔=反对/客体)，sub-(扔在下面=使服从/主题)，pro-(向前扔=投射/计划)，re-(扔回去=拒绝)，in-(往里扔=注入)'),
(8, 'pose / pon', '放、放置', 'im-(往上/里放=强加/征收)，ex-(向外放=暴露/揭露)，pro-(向前放=提议)，dis-(分开摆放=安排/使倾向于)，op-(对着放=反对)'),
(9, 'tend / tens / tent', '伸展、拉紧', 'con-(共同拉紧竞争=争辩/主张)，ex-(向外伸=延伸/扩展)，in-(向内拉紧集中=打算/意图)，pre-(提前伸出晃子=假装)，sus-(挂起来=暂停/悬而未决)'),
(10, 'vert / vers', '转、旋转', 'di-(分开转=转移注意力/使娱乐)，a-(转开=避免/防止)，sub-(从下面翻转=颠覆)，con-(彻底转=转变/使皈依)，re-(转回来=恢复/回复)');

SELECT setval('root_family_id_seq', 10);

-- 首批 24 张英一高价值卡片（含熟词僻义、词根簇、多例句轮换 examples[]）
INSERT INTO fsrs_card (domain, subject_tag, root_family_id, priority, front_payload, back_payload) VALUES
('EN_VOCAB', 'CORE_POLYSEMY', NULL, 10,
 '{"word":"address","phonetic":"/əˈdres/","examples":[{"en":"The newly appointed committee struggled to address the structural causes of inflation.","highlight":"address","source":"英一真题级语境 A"},{"en":"Any credible reform must first address the widening gap in digital infrastructure.","highlight":"address","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"处理；设法解决；探讨（英一绝对高频考法）","polysemyWarning":"考研阅读几乎不考“地址”，90% 考“处理/解决”或“向……发表演说”。","rootBreakdown":"ad-(朝向) + dress(拉直) → 把混乱朝向正面拉直 → 解决/处理","memoryHook":"面对问题不绕弯，正面拉直去解决。","collocations":["address an issue","address public concerns"]}'::jsonb),

('EN_VOCAB', 'CORE_POLYSEMY', NULL, 10,
 '{"word":"entertain","phonetic":"/ˌentəˈteɪn/","examples":[{"en":"Few economists today seriously entertain the notion that markets are entirely self-correcting.","highlight":"entertain","source":"英一真题级语境 A"},{"en":"The court declined to entertain any appeal lacking substantial new evidence.","highlight":"entertain","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"怀有（想法/怀疑）；考虑、受理（主张或上诉）","polysemyWarning":"极易误判为“娱乐”！在学术议论文中常表示“心里装着/认真考虑某种观点”。","rootBreakdown":"enter-(在中间) + tain(拿住) → 在心里一直拿住某念头 → 怀有/考虑","memoryHook":"把想法留在脑海里招待一番 → 怀有想法。","collocations":["entertain the idea","entertain doubts"]}'::jsonb),

('EN_VOCAB', 'CORE_POLYSEMY', NULL, 10,
 '{"word":"school","phonetic":"/skuːl/","examples":[{"en":"This rival school of thought insists that cognitive biases shape every rational choice.","highlight":"school","source":"英一真题级语境 A"},{"en":"Strict discipline schooled the young researchers to verify every assumption twice.","highlight":"school","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"n. 学派、流派；v. 训练、磨砺（使养成习惯）","polysemyWarning":"真题常见 a school of thought（一种学派/观点流派）以及动词“训练”。","rootBreakdown":"源自希腊语 skhole，原意为闲暇时的学术讨论场所 → 学派","memoryHook":"一派学术观点自成一“校” → 学派。","collocations":["school of thought","schooled in"]}'::jsonb),

('EN_VOCAB', 'CORE_POLYSEMY', NULL, 10,
 '{"word":"ground","phonetic":"/ɡraʊnd/","examples":[{"en":"Critics rejected the proposal on the grounds that it lacked empirical verification.","highlight":"grounds","source":"英一真题级语境 A"},{"en":"Their optimism is well grounded in decades of longitudinal climate observations.","highlight":"grounded","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"n. 理由、根据（常用复数 grounds）；v. 使有根据 / 使搁浅","polysemyWarning":"on the grounds that...（基于……理由）是英一阅读和翻译超高频固定框架！","rootBreakdown":"地面、根基 → 引申为立论的“依据/理由”","memoryHook":"站在坚实的地面上说话 → 有理有据。","collocations":["on the grounds that","be grounded in"]}'::jsonb),

('EN_VOCAB', 'CORE_POLYSEMY', NULL, 10,
 '{"word":"fuel","phonetic":"/ˈfjuːəl/","examples":[{"en":"Low interest rates have fueled an unprecedented surge in speculative housing demand.","highlight":"fueled","source":"英一真题级语境 A"},{"en":"Algorithmic recommendation often fuels polarization rather than constructive dialogue.","highlight":"fuels","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"v. 刺激、助长、加剧（情绪、趋势或争端）","polysemyWarning":"作动词时不要直译“加燃料”，考研常译为“刺激/助长/火上浇油”。","rootBreakdown":"燃料 → 往火里添柴加料 → 助长、加剧","memoryHook":"给趋势添一把柴 → 助长、加剧。","collocations":["fuel debate","fuel inflation"]}'::jsonb),

('EN_VOCAB', 'CORE_POLYSEMY', NULL, 10,
 '{"word":"reserve","phonetic":"/rɪˈzɜːv/","examples":[{"en":"Even supportive scholars express a measure of reserve regarding the study’s methodology.","highlight":"reserve","source":"英一真题级语境 A"},{"en":"The supreme court reserved judgment until both parties submitted financial disclosures.","highlight":"reserved","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"n. 保留态度、克制、谨慎；v. 保留（判断/权利）","polysemyWarning":"除了“预订/储备”，议论文里常考“对某观点持保留态度（with reserve）”。","rootBreakdown":"re-(向后) + serve(保持) → 往后留一手不全部表态 → 保留态度/克制","memoryHook":"话留三分往后收 → 保留意见、谨慎克制。","collocations":["without reserve","reserve judgment"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 1, 8,
 '{"word":"subscribe","phonetic":"/səbˈskraɪb/","examples":[{"en":"Many historians no longer subscribe to the view that industrial decline was inevitable.","highlight":"subscribe","source":"英一真题级语境 A"},{"en":"Readers who subscribe to independent journals expect rigorous fact-checking.","highlight":"subscribe","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"赞同、支持（某种观点，常接 to）；订阅","polysemyWarning":"subscribe to a theory/view 是“赞同某理论”，绝对不是“订阅一个理论”！","rootBreakdown":"sub-(在下面) + scribe(写) → 在文件下面签上名字 → 同意/认购","memoryHook":"在契约底下签名画押 → 赞同、支持。","collocations":["subscribe to the view"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 1, 8,
 '{"word":"prescribe","phonetic":"/prɪˈskraɪb/","examples":[{"en":"Strict regulations prescribe how tech giants must disclose algorithmic training data.","highlight":"prescribe","source":"英一真题级语境 A"},{"en":"Policy textbooks often prescribe universal solutions for vastly different local crises.","highlight":"prescribe","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"规定、指定（规则/做法）；开处方","polysemyWarning":"非医学语境下几乎全部考“（法律/制度/专家）明确规定、开出药方式对策”。","rootBreakdown":"pre-(提前) + scribe(写) → 提前白纸黑字写下来 → 规定、开处方","memoryHook":"事前写死条文 → 规定。","collocations":["prescribe rules","prescribe remedies"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 1, 8,
 '{"word":"ascribe","phonetic":"/əˈskraɪb/","examples":[{"en":"Analysts ascribe the sudden drop in productivity to fragmented remote workflows.","highlight":"ascribe","source":"英一真题级语境 A"},{"en":"Ancient chroniclers tended to ascribe natural disasters to moral failings of rulers.","highlight":"ascribe","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"把……归因于、归咎于（ascribe A to B）","polysemyWarning":"同义高频替换：attribute A to B / credit A to B。","rootBreakdown":"a-(朝向/给) + scribe(写) → 把原因记写到某事头上 → 归因于","memoryHook":"把账记到 B 头上 → 把 A 归因于 B。","collocations":["ascribe A to B"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 1, 8,
 '{"word":"circumscribe","phonetic":"/ˈsɜːkəmskraɪb/","examples":[{"en":"Tight fiscal constraints severely circumscribe the city’s ability to expand transit.","highlight":"circumscribe","source":"英一真题级语境 A"},{"en":"Constitutional safeguards are designed to circumscribe arbitrary executive power.","highlight":"circumscribe","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"限制、约束、划定界限","polysemyWarning":"高频阅读替换词，等价于 restrict / confine / limit。","rootBreakdown":"circum-(绕一圈) + scribe(画写) → 绕着圈画一道红线 → 限制范围","memoryHook":"画地为牢圈起来 → 限制、约束。","collocations":["circumscribe power","severely circumscribed"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 2, 6,
 '{"word":"circumspect","phonetic":"/ˈsɜːkəmspekt/","examples":[{"en":"Regulators have grown increasingly circumspect about approving unverified medical AI tools.","highlight":"circumspect","source":"英一真题级语境 A"},{"en":"A circumspect investor weighs downside risks before chasing speculative returns.","highlight":"circumspect","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"慎重的、周密的、小心翼翼的","polysemyWarning":"作者态度题高频褒义词，表示审慎（cautious / prudent）。","rootBreakdown":"circum-(周围) + spect(看) → 下决定前先环顾四周看清楚 → 慎重的","memoryHook":"左看右看再迈步 → 慎重的。","collocations":["be circumspect about"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 2, 6,
 '{"word":"conspicuous","phonetic":"/kənˈspɪkjuəs/","examples":[{"en":"The report was marked by a conspicuous absence of data from rural communities.","highlight":"conspicuous","source":"英一真题级语境 A"},{"en":"Conspicuous consumption often signals social status rather than practical utility.","highlight":"Conspicuous","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"显眼的、引人注目的、明显的","polysemyWarning":"常见搭配 conspicuous absence（刺眼的缺席/明显遗漏）和 conspicuous consumption（炫耀性消费）。","rootBreakdown":"con-(完全/共同) + spic(看) + -uous → 所有人一眼都能看见 → 显眼的","memoryHook":"大家共同盯着看的 → 显著的、显眼的。","collocations":["conspicuous absence","conspicuous consumption"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 3, 6,
 '{"word":"omit","phonetic":"/əˈmɪt/","examples":[{"en":"The summary deliberately omitted crucial dissenting opinions from the review panel.","highlight":"omitted","source":"英一真题级语境 A"},{"en":"Students frequently omit boundary checks when writing recursive tree algorithms.","highlight":"omit","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"省略、遗漏、故意略去","polysemyWarning":"阅读细节题常考“作者省略/未提及某因素”。","rootBreakdown":"o-(=ob-, 从旁走过) + mit(放/送) → 从旁边放过去不管 → 遗漏/省略","memoryHook":"顺手放过没写进去 → 遗漏。","collocations":["deliberately omit","omit details"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 4, 6,
 '{"word":"induce","phonetic":"/ɪnˈdjuːs/","examples":[{"en":"Subsidies alone rarely induce firms to adopt cleaner manufacturing technologies.","highlight":"induce","source":"英一真题级语境 A"},{"en":"Chronic sleep deprivation can induce measurable declines in working memory.","highlight":"induce","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"引起、诱发、促使（某人做某事）","polysemyWarning":"注意区分 induce（诱发/归纳）与 deduce（演绎推断）。","rootBreakdown":"in-(往里) + duce(引导) → 把人/结果引进去 → 诱发、促使","memoryHook":"一步步引上道 → 诱发、促使。","collocations":["induce sb to do","stress-induced"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 5, 6,
 '{"word":"detract","phonetic":"/dɪˈtrækt/","examples":[{"en":"Minor formatting flaws should not detract from the originality of the research.","highlight":"detract","source":"英一真题级语境 A"},{"en":"Endless pop-up notifications detract from deep cognitive focus during study.","highlight":"detract","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"减损、贬低、使大打折扣（常与 from 连用）","polysemyWarning":"阅读高频转折结构：sth does not detract from...（瑕不掩瑜）。","rootBreakdown":"de-(向下) + tract(拉) → 把价值往下拉拽 → 减损","memoryHook":"往下扯后腿 → 减损价值。","collocations":["detract from"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 6, 6,
 '{"word":"suppress","phonetic":"/səˈpres/","examples":[{"en":"Attempts to suppress public dissent often backfire in the age of decentralized media.","highlight":"suppress","source":"英一真题级语境 A"},{"en":"Certain immune drugs deliberately suppress inflammatory responses after transplantation.","highlight":"suppress","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"压制、镇压、抑制（情绪/反应/信息）","polysemyWarning":"在科技/社会类文章高频出现，对应 stifle / curb。","rootBreakdown":"sup-(在下面) + press(压) → 死死压在底下 → 压制、抑制","memoryHook":"按在下面不让冒头 → 压制。","collocations":["suppress evidence","suppress growth"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 7, 8,
 '{"word":"subject","phonetic":"/ˈsʌbdʒɪkt/ /səbˈdʒekt/","examples":[{"en":"Every drug candidate must be subjected to rigorous double-blind clinical trials.","highlight":"subjected","source":"英一真题级语境 A"},{"en":"Coastal cities remain particularly subject to extreme tidal flooding.","highlight":"subject","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"v. 使遭受、使经受（to）；adj. 易遭受……的 / 受……支配的；n. 实验对象","polysemyWarning":"三个高频考法全不是“科目”！记死 be subject to（易受/须遵守）和 subject A to B（使A经受B）。","rootBreakdown":"sub-(在下面) + ject(扔) → 扔到别人的支配之下 → 受制于/使经受","memoryHook":"被扔在下方任人摆布 → 受制于、经受。","collocations":["be subject to","subject A to B"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 8, 8,
 '{"word":"impose","phonetic":"/ɪmˈpəʊz/","examples":[{"en":"Lawmakers voted to impose stricter transparency mandates on automated hiring systems.","highlight":"impose","source":"英一真题级语境 A"},{"en":"We must avoid imposing modern ideological categories onto ancient institutions.","highlight":"imposing","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"强加（观点/限制于）；征收（税款）；迫使接受","polysemyWarning":"几乎固定搭配 impose A on B（把 A 硬压到 B 头上）。","rootBreakdown":"im-(向上/里) + pose(放) → 从上往下硬放上去 → 强加、征收","memoryHook":"硬往肩上放担子 → 强加。","collocations":["impose restrictions on","impose a tax"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 9, 8,
 '{"word":"contend","phonetic":"/kənˈtend/","examples":[{"en":"Several sociologists contend that urban isolation stems from car-centric planning.","highlight":"contend","source":"英一真题级语境 A"},{"en":"Small startups must contend with entrenched monopolies for scarce engineering talent.","highlight":"contend","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"主张、声称（后接 that 从句）；争夺、应对（with）","polysemyWarning":"论文作者引述他人观点时高频替代 argue / claim！","rootBreakdown":"con-(共同) + tend(拉紧/伸出) → 各自拉紧弓弦争辩 → 声称、竞争","memoryHook":"针锋相对地把观点伸出来 → 主张、争夺。","collocations":["contend that...","contend with"]}'::jsonb),

('EN_VOCAB', 'ROOT_FAMILY', 10, 6,
 '{"word":"avert","phonetic":"/əˈvɜːt/","examples":[{"en":"Timely central bank intervention helped avert a broader liquidity crisis.","highlight":"avert","source":"英一真题级语境 A"},{"en":"Policymakers cannot simply avert their eyes from demographic aging trends.","highlight":"avert","source":"英一真题级语境 B"}]}'::jsonb,
 '{"contextMeaning":"避免、防止（危险/危机）；转移（目光）","polysemyWarning":"比 avoid 更常用于“避免灾难/危机（avert a crisis）”。","rootBreakdown":"a-(=ab-, 离开) + vert(转) → 把车头转开避开悬崖 → 避免、转开","memoryHook":"及时打方向盘转开 → 避免危机。","collocations":["avert a crisis","avert one’s gaze"]}'::jsonb);

-- 8 句精选考研英一真题风格长难句（用于 3 层交互剥洋葱 + FSRS）
INSERT INTO fsrs_card (domain, subject_tag, root_family_id, priority, front_payload, back_payload) VALUES
('EN_SENTENCE', 'CONCESSION_AND_CONTRAST', NULL, 10,
 '{"sentence":"Far from being a sign of intellectual weakness, the willingness to revise one’s long-held stance reflects genuine rigor.","source":"英一阅读态度句型"}'::jsonb,
 '{"mainTexts":["the willingness to revise one’s long-held stance reflects genuine rigor"],"logicSignals":["Far from"],"clauses":[{"type":"介词短语让步否定前置","text":"Far from being a sign of intellectual weakness","role":"否定常见误区，反衬后文主句态度"},{"type":"不定式作后置定语","text":"to revise one’s long-held stance","role":"限定 willingness 的具体内容"}],"translation":"愿意修正自己固守已久的立场绝非思维软弱的表现，反而体现了真正的严谨。"}'::jsonb),

('EN_SENTENCE', 'INVERSION_AND_APPOSITIVE', NULL, 10,
 '{"sentence":"What matters most in long-term cognitive mastery is not how many hours one sits at a desk, but how deliberately one retrieves difficult concepts.","source":"英一主语从句 + 对比并列"}'::jsonb,
 '{"mainTexts":["What matters most in long-term cognitive mastery is not ..., but ...","how many hours one sits at a desk","how deliberately one retrieves difficult concepts"],"logicSignals":["not ...","but"],"clauses":[{"type":"What 引导主语从句","text":"What matters most in long-term cognitive mastery","role":"充当全句主语核心"},{"type":"not...but... 并列表语从句","text":"not how many hours... but how deliberately...","role":"构成对比强调作者核心论点"}],"translation":"在长期认知掌握中最重要的，不是一个人在书桌前坐了多少小时，而是他如何有意识地主动提取困难概念。"}'::jsonb),

('EN_SENTENCE', 'NESTED_RELATIVE', NULL, 8,
 '{"sentence":"Critics who dismiss basic science on the grounds that it yields no immediate commercial profit overlook the unpredictable pathways through which foundational discoveries reshape industry.","source":"英一双重从句嵌套"}'::jsonb,
 '{"mainTexts":["Critics ... overlook the unpredictable pathways"],"logicSignals":["on the grounds that"],"clauses":[{"type":"who 引导定语从句","text":"who dismiss basic science on the grounds that it yields no immediate commercial profit","role":"修饰主语 Critics，内部还嵌有 that 同位语从句"},{"type":"through which 引导定语从句","text":"through which foundational discoveries reshape industry","role":"修饰宾语 pathways"}],"translation":"那些以基础科学不能立刻带来商业利润为由而轻视它的人，忽略了基础发现重塑产业的不可预测路径。"}'::jsonb),

('EN_SENTENCE', 'PARTICIPLE_MODIFIER', NULL, 8,
 '{"sentence":"Constrained by legacy architectures designed decades ago, many institutions struggle to adapt to workloads demanding real-time responsiveness.","source":"英一过去/现在分词前后夹击"}'::jsonb,
 '{"mainTexts":["many institutions struggle to adapt to workloads"],"logicSignals":["Constrained by"],"clauses":[{"type":"过去分词短语作原因状语","text":"Constrained by legacy architectures designed decades ago","role":"交代主语受限的原因，内含 designed... 作后置定语"},{"type":"现在分词短语作后置定语","text":"demanding real-time responsiveness","role":"修饰 workloads"}],"translation":"受限于几十年前设计的遗留架构，许多机构难以为需要实时响应的工作负载做出调整。"}'::jsonb),

('EN_SENTENCE', 'THAT_CLAUSE_STACK', NULL, 8,
 '{"sentence":"There is growing consensus among neuroscientists that brief periods of quiet waking rest, rather than continuous cramming, enable the brain to consolidate newly encoded memories.","source":"英一同位语从句 + 插入对比"}'::jsonb,
 '{"mainTexts":["There is growing consensus ... that ..."],"logicSignals":["rather than"],"clauses":[{"type":"that 引导同位语从句","text":"that brief periods of quiet waking rest ... enable the brain to consolidate newly encoded memories","role":"解释 consensus 的具体内容"},{"type":"rather than 插入对比成分","text":"rather than continuous cramming","role":"否定连续死记硬背，突出清醒静默休息"}],"translation":"神经科学家越来越达成共识：短暂的安静清醒休息，而非连续不断地硬塞，使大脑能够巩固新编码的记忆。"}'::jsonb),

('EN_SENTENCE', 'PARALLEL_AND_ELLIPSIS', NULL, 6,
 '{"sentence":"Technological breakthroughs rarely eliminate human labor altogether; instead, they redefine which tasks command economic value and which become routine.","source":"英一分号转折 + 并列宾语从句"}'::jsonb,
 '{"mainTexts":["Technological breakthroughs rarely eliminate human labor altogether","they redefine which tasks command economic value and which become routine"],"logicSignals":["instead"],"clauses":[{"type":"分号前后语义递进/转折","text":"rarely eliminate ...; instead, they redefine ...","role":"先破后立，考研阅读最爱考的解题句"},{"type":"并列 which 宾语从句","text":"which tasks command economic value and which become routine","role":"作 redefine 的双宾语"}],"translation":"技术突破很少彻底消灭人类劳动；相反，它们重新定义了哪些任务具有经济价值，哪些会沦为常规操作。"}'::jsonb);
