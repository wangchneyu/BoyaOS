-- V4: BoyaOS V2 — 408 王道知识图谱预设骨架、个人长期陪伴记忆、城市天气与隐私设置

ALTER TABLE app_setting
    ADD COLUMN IF NOT EXISTS city_name VARCHAR(64) NOT NULL DEFAULT '北京',
    ADD COLUMN IF NOT EXISTS city_lat DOUBLE PRECISION NOT NULL DEFAULT 39.9042,
    ADD COLUMN IF NOT EXISTS city_lon DOUBLE PRECISION NOT NULL DEFAULT 116.4074,
    ADD COLUMN IF NOT EXISTS share_journal_mood_with_agent BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS agent_memory (
    id BIGSERIAL PRIMARY KEY,
    category VARCHAR(32) NOT NULL DEFAULT 'HABIT', -- STUDY / SLEEP / DIET / CLOTHING / HABIT / MOOD
    content TEXT NOT NULL,
    pinned BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO agent_memory (category, content, pinned) VALUES
('STUDY', '唯一目标锁定北京大学计算机学院 081200 计算机科学与技术学硕（11408），保持长期稳态节奏。', TRUE),
('DIET', '午餐优先蛋白+蔬菜均衡搭配，避开高碳水重油以防下午 14:00 408/英语一晕碳犯困。', TRUE),
('SLEEP', '使用华为手表监测睡眠：平时 3 秒微录时长与睡眠分，周日导入官方数据包精修深睡与静息心率。', TRUE);

-- 预设 28 个 408 核心考纲节点（DS 7 / CO 7 / OS 7 / CN 7）
INSERT INTO knowledge_node (subject, node_code, title, mastery_status, summary_tags, pos_x, pos_y) VALUES
-- 数据结构 DS (左上象限)
('DS', 'DS_LINEAR', '线性表与栈队列', 'NOT_STARTED', '["时间复杂度","顺序表/链表","循环队列","表达式求值"]'::jsonb, -380, -240),
('DS', 'DS_STRING', '串与 KMP 模式匹配', 'NOT_STARTED', '["next数组","nextval优化","朴素匹配"]'::jsonb, -230, -280),
('DS', 'DS_TREE', '二叉树与线索/哈夫曼', 'NOT_STARTED', '["遍历序列还原","带权路径长度WPL","并查集"]'::jsonb, -380, -130),
('DS', 'DS_BST_AVL', 'BST / AVL / 红黑树', 'NOT_STARTED', '["平衡旋转","红黑树黑高","查找长度ASL"]'::jsonb, -220, -160),
('DS', 'DS_BTREE', 'B 树与 B+ 树', 'NOT_STARTED', '["多路平衡查找","磁盘块索引","分裂与合并"]'::jsonb, -90, -210),
('DS', 'DS_GRAPH', '图与最短路径/MST', 'NOT_STARTED', '["BFS/DFS","Dijkstra","Prim/Kruskal","拓扑排序/AOE"]'::jsonb, -340, -20),
('DS', 'DS_SORT_HASH', '散列表与内外排序', 'NOT_STARTED', '["拉链/开放定址","快排/堆排/归并","外部归并置换选择"]'::jsonb, -170, -40),

-- 计算机组成原理 CO (右上象限)
('CO', 'CO_DATA', '定点数/IEEE754 浮点', 'NOT_STARTED', '["补码溢出","规格化","舍入与阶码"]'::jsonb, 140, -270),
('CO', 'CO_MEM', '主存扩展与双口/交叉', 'NOT_STARTED', '["位扩展/字扩展","低位交叉编址","DRAM刷新"]'::jsonb, 310, -250),
('CO', 'CO_CACHE', 'Cache 映射与一致性', 'NOT_STARTED', '["直接/全相联/组相联","LRU替换","写回法/写直达"]'::jsonb, 120, -160),
('CO', 'CO_ISA', '指令格式与寻址方式', 'NOT_STARTED', '["定长/扩展操作码","相对/基址/变址寻址","CISC/RISC"]'::jsonb, 340, -140),
('CO', 'CO_CPU_PIPE', '数据通路与五段流水线', 'NOT_STARTED', '["单周期/微程序","结构/数据/控制冒险","旁路转发"]'::jsonb, 220, -60),
('CO', 'CO_BUS', '总线仲裁与定时传输', 'NOT_STARTED', '["链式/独立请求","同步/异步通信","突发传输带宽"]'::jsonb, 390, -30),
('CO', 'CO_IO', '中断系统与 DMA 传输', 'NOT_STARTED', '["中断隐指令","多重中断屏蔽字","周期挪用DMA"]'::jsonb, 160, 40),

-- 操作系统 OS (左下象限)
('OS', 'OS_PROC', '进程线程与状态转换', 'NOT_STARTED', '["PCB/TCB","用户态/内核态切换","中断与系统调用"]'::jsonb, -280, 120),
('OS', 'OS_SCHED', 'CPU 调度与多级反馈', 'NOT_STARTED', '["周转/带权周转时间","SRTF/RR","多级反馈队列"]'::jsonb, -400, 210),
('OS', 'OS_SYNC', '进程同步互斥与死锁', 'NOT_STARTED', '["PV信号量","管程","银行家算法","死锁四条件"]'::jsonb, -230, 240),
('OS', 'OS_VM', '虚拟内存与页式管理', 'NOT_STARTED', '["二级页表","TLB快表","缺页中断","LRU/Clock置换"]'::jsonb, -60, 130),
('OS', 'OS_FILE', '文件系统与索引节点', 'NOT_STARTED', '["混合索引inode","FAT/链接分配","硬链接/软链接"]'::jsonb, -110, 260),
('OS', 'OS_DISK', '磁盘调度与 RAID', 'NOT_STARTED', '["SCAN/C-SCAN","寻道旋转延迟","引导块"]'::jsonb, -350, 310),
('OS', 'OS_IO', 'I/O 缓冲与 Spooling', 'NOT_STARTED', '["双缓冲/循环缓冲","设备独立性","假脱机技术"]'::jsonb, 10, 240),

-- 计算机网络 CN (右下象限)
('CN', 'CN_PHY', '奈氏/香农与编码调制', 'NOT_STARTED', '["码元速率","信噪比容量","曼彻斯特编码"]'::jsonb, 390, 120),
('CN', 'CN_LINK', '差错控制与 CSMA/CD', 'NOT_STARTED', '["CRC校验","停止等待/GBN/SR","退避算法","交换机自学习"]'::jsonb, 240, 140),
('CN', 'CN_IP', 'IPv4/CIDR 与 NAT/ARP', 'NOT_STARTED', '["子网划分","最长前缀匹配","分片偏移","ARP广播"]'::jsonb, 360, 230),
('CN', 'CN_ROUTE', '路由协议 RIP/OSPF/BGP', 'NOT_STARTED', '["距离向量","链路状态Dijkstra","自治系统路径向量"]'::jsonb, 180, 260),
('CN', 'CN_TCP', 'TCP 可靠传输与拥塞控制', 'NOT_STARTED', '["三次握手/四次挥手","流量控制窗口","慢开始/快重传/快恢复"]'::jsonb, 120, 170),
('CN', 'CN_UDP', 'UDP 与多路复用', 'NOT_STARTED', '["无连接首部","伪首部校验和","套接字Socket"]'::jsonb, 270, 320),
('CN', 'CN_APP', 'DNS / HTTP / SMTP', 'NOT_STARTED', '["递归/迭代查询","持久连接流水线","Cookie/Session"]'::jsonb, 390, 320)
ON CONFLICT (node_code) DO NOTHING;

-- 预设 26 条高价值跨科与科内关联边
INSERT INTO knowledge_edge (source_node_id, target_node_id, relation_type, description)
SELECT s.id, t.id, v.rel, v.descr
FROM (VALUES
    -- 跨科核心综合链（408 真题高频大题桥）
    ('CO_CACHE', 'OS_VM', 'SHARED_MECHANISM', '局部性原理同构：Cache/TLB 硬件加速 OS 虚实地址页表转换'),
    ('CO_MEM', 'OS_VM', 'PREREQUISITE', '物理主存编址与带宽特性决定页框布局与访存开销'),
    ('CO_IO', 'OS_PROC', 'PREREQUISITE', '硬件中断隐指令与关中断机制是系统调用与进程上下文切换基石'),
    ('CO_IO', 'OS_IO', 'SHARED_MECHANISM', '硬件 DMA/中断控制与 OS 缓冲区/Spooling 协同提升吞吐'),
    ('DS_BTREE', 'OS_FILE', 'SHARED_MECHANISM', 'B/B+ 树多路索引直接支撑磁盘文件系统与数据库检索'),
    ('DS_LINEAR', 'OS_SCHED', 'SHARED_MECHANISM', '就绪队列与多级反馈队列底层依赖队列与链表结构'),
    ('DS_LINEAR', 'CN_TCP', 'SHARED_MECHANISM', 'TCP 发送/接收滑动窗口缓冲区本质为有界队列管理'),
    ('DS_GRAPH', 'CN_ROUTE', 'SHARED_MECHANISM', 'OSPF 链路状态用 Dijkstra，RIP 距离向量对应 Bellman-Ford'),
    ('DS_SORT_HASH', 'CO_CACHE', 'ANALOGY', '组相联 Cache 映射与散列表取模分桶思路高度同构'),
    ('OS_SYNC', 'CN_TCP', 'ANALOGY', '生产者-消费者有界缓冲与 TCP 流量控制滑动窗口机制同构'),
    ('OS_VM', 'CO_CPU_PIPE', 'SHARED_MECHANISM', '流水线访存段触发 TLB 缺失或指令缺页时的精确异常协同'),
    ('CO_ISA', 'CO_CPU_PIPE', 'PREREQUISITE', '指令格式与寻址方式决定数据通路控制信号与流水线划分'),
    ('CO_DATA', 'CO_CPU_PIPE', 'PREREQUISITE', 'ALU 补码运算与标志位支撑分支跳转与异常检测'),
    ('DS_TREE', 'DS_BST_AVL', 'EXTENDS', '二叉树性质延伸出动态查找树与旋转平衡'),
    ('DS_BST_AVL', 'DS_BTREE', 'EXTENDS', '从内存二叉平衡树演化到外存多路平衡查找树'),
    ('DS_TREE', 'DS_SORT_HASH', 'SHARED_MECHANISM', '完全二叉树数组表示直接支撑堆排序与优先队列'),
    ('OS_PROC', 'OS_SCHED', 'PREREQUISITE', '进程状态转换是 CPU 调度算法触发的直接前提'),
    ('OS_PROC', 'OS_SYNC', 'EXTENDS', '并发进程共享临界资源引出同步互斥与死锁问题'),
    ('OS_FILE', 'OS_DISK', 'SHARED_MECHANISM', '文件物理分配方式直接决定磁盘寻道与 I/O 调度效率'),
    ('CN_PHY', 'CN_LINK', 'PREREQUISITE', '信道带宽与码元传输支撑帧定界、CRC 与介质访问控制'),
    ('CN_LINK', 'CN_TCP', 'ANALOGY', '数据链路层 GBN/SR 滑动窗口与传输层 TCP 可靠传输一脉相承'),
    ('CN_IP', 'CN_ROUTE', 'PREREQUISITE', 'CIDR 前缀聚合与转发表结构是动态路由协议收敛的基础'),
    ('CN_IP', 'CN_TCP', 'PREREQUISITE', 'IP 尽最大努力交付与分片之上由 TCP 构建端到端可靠字节流'),
    ('CN_TCP', 'CN_APP', 'PREREQUISITE', 'HTTP/SMTP 等应用层协议依赖 TCP 连接管理与拥塞特性'),
    ('CN_UDP', 'CN_APP', 'PREREQUISITE', 'DNS 域名解析默认基于低开销 UDP 报文交互'),
    ('CO_BUS', 'CO_IO', 'PREREQUISITE', '总线仲裁与突发传输直接约束 DMA 周期挪用带宽上限')
) AS v(src_code, dst_code, rel, descr)
JOIN knowledge_node s ON s.node_code = v.src_code
JOIN knowledge_node t ON t.node_code = v.dst_code
ON CONFLICT (source_node_id, target_node_id, relation_type) DO NOTHING;
