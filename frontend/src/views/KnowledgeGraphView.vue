<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import ForceGraph, { type LinkObject, type NodeObject } from 'force-graph'
import { useMessage } from 'naive-ui'
import {
  BrainCircuit,
  Compass,
  Edit3,
  Eye,
  FileText,
  Layers,
  Link2,
  Maximize2,
  Network,
  Plus,
  RotateCcw,
  Save,
  Search,
  Sparkles,
  Trash2,
  X
} from 'lucide-vue-next'
import MarkdownView from '@/components/common/MarkdownView.vue'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import { useHotkeys } from '@/composables/useHotkeys'
import type {
  Cs408Subject,
  FsrsCardView,
  GraphView,
  KnowledgeEdge,
  KnowledgeNode,
  MasteryStatus,
  RecommendedNode
} from '@/types'

interface FGNode extends NodeObject {
  id: number
  subject: Cs408Subject
  nodeCode: string
  title: string
  masteryStatus: MasteryStatus
  summaryTags: string[]
  degree: number
  hasNote: boolean
}

interface FGLink extends LinkObject {
  id: number
  source: number | FGNode
  target: number | FGNode
  relationType: KnowledgeEdge['relationType']
  description: string
  isCross: boolean
}

const message = useMessage()
const agentStore = useAgentStore()
const route = useRoute()

const graphData = ref<GraphView | null>(null)
const recommendations = ref<RecommendedNode[]>([])
const nodeCards = ref<FsrsCardView[]>([])
const due408Queue = ref<FsrsCardView[]>([])
const show408QuizModal = ref(false)
const quizIdx = ref(0)
const quizFlipped = ref(false)
const conceptForm = ref({ question: '', answer: '', hint: '' })
const creatingConcept = ref(false)
const extractingFromNote = ref(false)
const subjectFilter = ref<'ALL' | Cs408Subject>('ALL')
const searchQuery = ref('')
const selectedNodeId = ref<number | null>(null)
const hoveredNodeId = ref<number | null>(null)
const hoveredLinkInfo = ref<string>('')

const canvasHostRef = ref<HTMLElement | null>(null)
let fg: ForceGraph | null = null
let resizeObserver: ResizeObserver | null = null
let currentNodes: FGNode[] = []
let currentLinks: FGLink[] = []
let neighborMap = new Map<number, Set<number>>()

const showNodeModal = ref(false)
const showEdgeModal = ref(false)

// V2.5: 节点详情三 Tab（考情与笔记 / 考点与双链 / 抽背卡）
const inspectorTab = ref<'NOTES' | 'LINKS' | 'FSRS'>('NOTES')
const nodeNoteDraft = ref('')
const noteEditing = ref(false)
const showSplitNoteModal = ref(false)
const savingNote = ref(false)

// 考点标签行内增删
const addingTag = ref(false)
const newTagInput = ref('')

// 95分升华：15秒闭卷自检通关弹窗 (Recall Gate)
const showRecallModal = ref(false)
const recallRevealed = ref(false)

const newNodeForm = ref<{ subject: Cs408Subject; title: string; tagsText: string }>({
  subject: 'DS',
  title: '',
  tagsText: ''
})

const newEdgeForm = ref<{
  sourceNodeId: number | null
  targetNodeId: number | null
  relationType: 'PREREQUISITE' | 'SHARED_MECHANISM' | 'ANALOGY' | 'EXTENDS'
  description: string
}>({
  sourceNodeId: null,
  targetNodeId: null,
  relationType: 'SHARED_MECHANISM',
  description: ''
})

const subjectMeta: Record<Cs408Subject, { name: string; color: string }> = {
  DS: { name: '数据结构', color: '#2dd4bf' },
  CO: { name: '计组原理', color: '#f59e0b' },
  OS: { name: '操作系统', color: '#38bdf8' },
  CN: { name: '计算机网络', color: '#a78bfa' }
}

const statusMeta: Record<MasteryStatus, { label: string; type: 'default' | 'warning' | 'success' }> = {
  NOT_STARTED: { label: '未开始', type: 'default' },
  LEARNING: { label: '学习中', type: 'warning' },
  COMPLETED: { label: '已掌握', type: 'success' }
}

const relationLabels: Record<string, string> = {
  PREREQUISITE: '前置基础',
  SHARED_MECHANISM: '底层同构',
  ANALOGY: '跨科类比',
  EXTENDS: '延伸演化'
}

const selectedNode = computed<KnowledgeNode | null>(() => {
  if (!graphData.value || selectedNodeId.value === null) return null
  return graphData.value.nodes.find((n) => n.id === selectedNodeId.value) || null
})

const nodeById = computed(() => {
  const m = new Map<number, KnowledgeNode>()
  for (const n of graphData.value?.nodes || []) m.set(n.id, n)
  return m
})

const relatedEdges = computed(() => {
  if (!graphData.value || !selectedNode.value) return []
  const id = selectedNode.value.id
  return graphData.value.edges
    .filter((e) => e.sourceNodeId === id || e.targetNodeId === id)
    .map((e) => {
      const isOutgoing = e.sourceNodeId === id
      const other = nodeById.value.get(isOutgoing ? e.targetNodeId : e.sourceNodeId)
      return { edge: e, isOutgoing, other }
    })
    .filter((item) => Boolean(item.other))
})

const nodeOptions = computed(() =>
  (graphData.value?.nodes || []).map((n) => ({
    label: `[${subjectMeta[n.subject]?.name || n.subject}] ${n.title}`,
    value: n.id
  }))
)

function getEndpointId(ep: number | string | NodeObject | undefined): number {
  if (typeof ep === 'number') return ep
  if (typeof ep === 'string') return Number(ep)
  if (ep && typeof ep === 'object' && 'id' in ep) return Number(ep.id)
  return -1
}

function isHighlightedNode(id: number): boolean {
  // 仅在鼠标主动悬停节点时开启邻居聚光灯，常态下全星云明亮可见
  const focusId = hoveredNodeId.value
  if (focusId === null) return true
  if (id === focusId) return true
  return neighborMap.get(focusId)?.has(id) ?? false
}

function isHighlightedLink(link: FGLink): boolean {
  const focusId = hoveredNodeId.value
  if (focusId === null) return true
  const s = getEndpointId(link.source)
  const t = getEndpointId(link.target)
  return s === focusId || t === focusId
}

function rebuildGraphData() {
  if (!graphData.value) return
  const visibleNodes = graphData.value.nodes.filter(
    (n) => subjectFilter.value === 'ALL' || n.subject === subjectFilter.value
  )
  const visibleIds = new Set(visibleNodes.map((n) => n.id))
  const visibleEdges = graphData.value.edges.filter(
    (e) => visibleIds.has(e.sourceNodeId) && visibleIds.has(e.targetNodeId)
  )

  // 计算邻居表与度数（度数越高的枢纽节点越大）
  const deg = new Map<number, number>()
  const nMap = new Map<number, Set<number>>()
  for (const n of visibleNodes) {
    deg.set(n.id, 0)
    nMap.set(n.id, new Set())
  }
  for (const e of visibleEdges) {
    deg.set(e.sourceNodeId, (deg.get(e.sourceNodeId) || 0) + 1)
    deg.set(e.targetNodeId, (deg.get(e.targetNodeId) || 0) + 1)
    nMap.get(e.sourceNodeId)?.add(e.targetNodeId)
    nMap.get(e.targetNodeId)?.add(e.sourceNodeId)
  }
  neighborMap = nMap

  // 保留已有物理坐标，避免切换状态时整个星云重置跳动
  const prevPos = new Map<number, { x?: number; y?: number }>()
  for (const pn of currentNodes) {
    prevPos.set(pn.id, { x: pn.x, y: pn.y })
  }

  // 四科宽敞双环象限初始分布（适配完整 52 节点 408 全考纲星云，避免拥挤重叠）
  const quadAnchor: Record<Cs408Subject, { cx: number; cy: number }> = {
    DS: { cx: -290, cy: -210 },
    CO: { cx: 290, cy: -210 },
    OS: { cx: -290, cy: 210 },
    CN: { cx: 290, cy: 210 }
  }

  const subjectTotals: Record<string, number> = {}
  for (const n of visibleNodes) {
    subjectTotals[n.subject] = (subjectTotals[n.subject] || 0) + 1
  }

  const subjectIdxCounter: Record<string, number> = {}
  currentNodes = visibleNodes.map((n) => {
    const old = prevPos.get(n.id)
    const anc = quadAnchor[n.subject] || { cx: 0, cy: 0 }
    const k = subjectIdxCounter[n.subject] || 0
    subjectIdxCounter[n.subject] = k + 1
    const totalInSubj = Math.max(1, subjectTotals[n.subject] || 13)
    const angle = (k / totalInSubj) * Math.PI * 2 + (k % 2) * 0.25
    const radius = k % 2 === 0 ? 88 : 168
    return {
      id: n.id,
      subject: n.subject,
      nodeCode: n.nodeCode,
      title: n.title,
      masteryStatus: n.masteryStatus,
      summaryTags: n.summaryTags || [],
      degree: deg.get(n.id) || 1,
      hasNote: Boolean(n.noteMd && n.noteMd.trim()),
      x: old?.x ?? anc.cx + Math.cos(angle) * radius,
      y: old?.y ?? anc.cy + Math.sin(angle) * radius
    }
  })

  const subjById = new Map(visibleNodes.map((n) => [n.id, n.subject]))
  currentLinks = visibleEdges.map((e) => ({
    id: e.id,
    source: e.sourceNodeId,
    target: e.targetNodeId,
    relationType: e.relationType,
    description: e.description,
    isCross: subjById.get(e.sourceNodeId) !== subjById.get(e.targetNodeId)
  }))

  fg?.graphData({ nodes: currentNodes, links: currentLinks })
}

function initForceGraph() {
  if (!canvasHostRef.value) return
  const rect = canvasHostRef.value.getBoundingClientRect()

  let hasAutoFitted = false

  const instance = new ForceGraph(canvasHostRef.value)
    .width(Math.max(320, Math.floor(rect.width)))
    .height(Math.max(460, Math.floor(rect.height)))
    .backgroundColor('rgba(0,0,0,0)')
    .cooldownTicks(140)
    .d3AlphaDecay(0.025)
    .d3VelocityDecay(0.32)
    .minZoom(0.4)
    .maxZoom(4.5)
    .nodeRelSize(5)
    .linkCurvature(0.1)
    .linkWidth((link) => {
      const l = link as FGLink
      if (!isHighlightedLink(l)) return 0.4
      if (hoveredNodeId.value !== null) return l.isCross ? 1.8 : 1.2
      return l.isCross ? 1.1 : 0.7
    })
    .linkColor((link) => {
      const l = link as FGLink
      if (!isHighlightedLink(l)) return 'rgba(148, 163, 184, 0.06)'
      if (hoveredNodeId.value !== null) {
        return l.isCross ? 'rgba(94, 234, 212, 0.75)' : 'rgba(148, 163, 184, 0.48)'
      }
      return l.isCross ? 'rgba(45, 212, 191, 0.28)' : 'rgba(148, 163, 184, 0.18)'
    })
    .linkDirectionalParticles((link) => {
      const l = link as FGLink
      return l.isCross && hoveredNodeId.value !== null && isHighlightedLink(l) ? 2 : 0
    })
    .linkDirectionalParticleWidth(2.2)
    .linkDirectionalParticleSpeed(0.005)
    .linkDirectionalParticleColor(() => '#5eead4')
    .linkDirectionalArrowLength(0)
    .nodeCanvasObject((node, ctx, globalScale) => {
      const n = node as FGNode
      const x = n.x ?? 0
      const y = n.y ?? 0
      const color = subjectMeta[n.subject]?.color || '#2dd4bf'
      const isSelected = n.id === selectedNodeId.value
      const isHovered = n.id === hoveredNodeId.value
      const lit = isHighlightedNode(n.id)
      const isCompleted = n.masteryStatus === 'COMPLETED'
      const isLearning = n.masteryStatus === 'LEARNING'

      // Obsidian 风格小巧精致实心星点（度数高略大）
      const baseR = 3.8 + Math.min(3.4, n.degree * 0.7)
      const r = isSelected || isHovered ? baseR + 1.6 : baseR

      ctx.save()
      ctx.globalAlpha = lit ? 1 : 0.14

      // 柔和微光晕（仅选中/悬停/已掌握时出现）
      if (isSelected || isHovered || isCompleted) {
        ctx.beginPath()
        ctx.arc(x, y, r + (isSelected || isHovered ? 7 : 4.5), 0, 2 * Math.PI)
        const grad = ctx.createRadialGradient(x, y, r * 0.4, x, y, r + (isSelected || isHovered ? 7 : 4.5))
        grad.addColorStop(0, `${color}55`)
        grad.addColorStop(1, `${color}00`)
        ctx.fillStyle = grad
        ctx.fill()
      }

      // 精致实心圆点
      ctx.beginPath()
      ctx.arc(x, y, r, 0, 2 * Math.PI)
      ctx.fillStyle = isCompleted ? color : isLearning ? `${color}cc` : `${color}66`
      ctx.fill()

      if (isSelected || isHovered) {
        ctx.lineWidth = 1.6 / Math.max(0.8, Math.sqrt(globalScale))
        ctx.strokeStyle = '#ffffff'
        ctx.stroke()
      }

      // 若该节点已沉淀考情与复盘笔记，在右下方画一个细腻的亮青圆点
      if (n.hasNote) {
        ctx.beginPath()
        ctx.arc(x + r * 0.78, y + r * 0.78, 2.3, 0, 2 * Math.PI)
        ctx.fillStyle = '#5eead4'
        ctx.fill()
      }

      // 干净无框文字（Obsidian 原生质感，带轻微文字阴影不糊不脏）
      const fontSize = Math.max(8.5, Math.min(12, 10.5 / Math.pow(globalScale, 0.35)))
      ctx.font = `${isSelected || isHovered ? 600 : 400} ${fontSize}px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif`
      ctx.textAlign = 'center'
      ctx.textBaseline = 'top'
      ctx.shadowColor = 'rgba(8, 13, 20, 0.95)'
      ctx.shadowBlur = 4
      ctx.fillStyle = isSelected || isHovered ? '#f8fafc' : 'rgba(203, 213, 225, 0.85)'
      ctx.fillText(n.title, x, y + r + 4.5)

      ctx.restore()
    })
    .nodePointerAreaPaint((node, paintColor, ctx) => {
      const n = node as FGNode
      const r = 11 + Math.min(4, n.degree)
      ctx.fillStyle = paintColor
      ctx.beginPath()
      ctx.arc(n.x ?? 0, n.y ?? 0, r, 0, 2 * Math.PI)
      ctx.fill()
    })
    .onNodeHover((node) => {
      hoveredNodeId.value = node ? (node as FGNode).id : null
      if (canvasHostRef.value) {
        canvasHostRef.value.style.cursor = node ? 'pointer' : 'grab'
      }
    })
    .onLinkHover((link) => {
      if (!link) {
        hoveredLinkInfo.value = ''
        return
      }
      const l = link as FGLink
      hoveredLinkInfo.value = `${relationLabels[l.relationType] || l.relationType}：${l.description}`
    })
    .onNodeClick((node) => {
      const n = node as FGNode
      selectedNodeId.value = n.id
      if (typeof n.x === 'number' && typeof n.y === 'number') {
        fg?.centerAt(n.x, n.y, 450)
      }
    })
    .onBackgroundClick(() => {
      hoveredLinkInfo.value = ''
    })
    .onEngineStop(() => {
      if (!hasAutoFitted) {
        hasAutoFitted = true
        fg?.zoomToFit(450, 52)
      }
    })

  // 强斥力 + 宽松边长 + 节点防碰撞排斥力（适配 52 节点星云呼吸空间）
  const charge = instance.d3Force('charge') as { strength?: (v: number) => { distanceMax?: (d: number) => void } } | undefined
  charge?.strength?.(-380)?.distanceMax?.(420)
  const linkForce = instance.d3Force('link') as {
    distance?: (fn: (l: FGLink) => number) => { strength?: (v: number) => void }
  } | undefined
  linkForce?.distance?.((l: FGLink) => (l.isCross ? 175 : 112))?.strength?.(0.28)

  // 极轻度中心防飘散 + 强防重叠碰撞力（保证每个节点文字有充足呼吸空间）
  instance.d3Force('antiOverlap', (alpha: number) => {
    const minDist = 84
    for (let i = 0; i < currentNodes.length; i++) {
      const a = currentNodes[i]
      // 极轻度向心防止孤立节点飘太远
      a.vx = (a.vx || 0) - (a.x || 0) * alpha * 0.018
      a.vy = (a.vy || 0) - (a.y || 0) * alpha * 0.018
      for (let j = i + 1; j < currentNodes.length; j++) {
        const b = currentNodes[j]
        const dx = (b.x || 0) - (a.x || 0)
        const dy = (b.y || 0) - (a.y || 0)
        const dist = Math.hypot(dx, dy) || 0.01
        if (dist < minDist) {
          const push = ((minDist - dist) / dist) * 0.42
          const ox = dx * push
          const oy = dy * push
          a.vx = (a.vx || 0) - ox
          a.vy = (a.vy || 0) - oy
          b.vx = (b.vx || 0) + ox
          b.vy = (b.vy || 0) + oy
        }
      }
    }
  })

  fg = instance
  rebuildGraphData()
  setTimeout(() => {
    fg?.zoomToFit(450, 52)
  }, 650)

  resizeObserver = new ResizeObserver((entries) => {
    for (const entry of entries) {
      const { width, height } = entry.contentRect
      if (width > 100 && height > 100) {
        fg?.width(Math.floor(width)).height(Math.floor(height))
      }
    }
  })
  resizeObserver.observe(canvasHostRef.value)
}

function focusNodeById(id: number) {
  selectedNodeId.value = id
  const target = currentNodes.find((n) => n.id === id)
  if (target && typeof target.x === 'number' && typeof target.y === 'number') {
    fg?.centerAt(target.x, target.y, 500)
    fg?.zoom(2.2, 500)
  }
}

function handleSearchEnter() {
  const q = searchQuery.value.trim().toLowerCase()
  if (!q) return
  const hit = currentNodes.find(
    (n) => n.title.toLowerCase().includes(q) || n.summaryTags.some((t) => t.toLowerCase().includes(q))
  )
  if (hit) {
    focusNodeById(hit.id)
    message.success(`已定位节点：${hit.title}`)
  } else {
    message.warning(`未找到包含「${searchQuery.value}」的 408 节点`)
  }
}

function resetCamera() {
  fg?.zoomToFit(450, 60)
}

function reheatPhysics() {
  fg?.d3ReheatSimulation()
}

async function load408Meta() {
  const [recs, dueQ] = await Promise.all([
    api.getGraphRecommendations(2).catch(() => []),
    api.getDueQueue('CS408_CONCEPT', false, 0, false).catch(() => null)
  ])
  recommendations.value = recs
  due408Queue.value = dueQ?.cards || []
}

async function loadSelectedNodeCards() {
  if (!selectedNode.value) {
    nodeCards.value = []
    return
  }
  nodeCards.value = await api.listCardsByTag('CS408_CONCEPT', selectedNode.value.nodeCode).catch(() => [])
}

async function loadGraph() {
  graphData.value = await api.getGraph()
  const qNode = Number(route.query.node)
  if (selectedNodeId.value === null && graphData.value.nodes.length > 0) {
    const fromQuery = qNode ? graphData.value.nodes.find((n) => n.id === qNode) : undefined
    const hub = fromQuery || graphData.value.nodes.find((n) => n.nodeCode === 'OS_VM') || graphData.value.nodes[0]
    selectedNodeId.value = hub.id
  }
  await nextTick()
  if (!fg) {
    initForceGraph()
  } else {
    rebuildGraphData()
  }
  if (qNode) {
    setTimeout(() => focusNodeById(qNode), 350)
  }
  void load408Meta()
}

async function confirmStatusDirect(status: MasteryStatus) {
  if (!selectedNode.value) return
  const updated = await api.updateGraphNode(selectedNode.value.id, { masteryStatus: status })
  showRecallModal.value = false
  await loadGraph()
  message.success(`已标记「${updated.title}」为 ${statusMeta[status].label}`)
}

function openRecallGate() {
  if (!selectedNode.value) return
  recallRevealed.value = false
  showRecallModal.value = true
}

async function setStatus(status: MasteryStatus) {
  if (!selectedNode.value) return
  if (status === 'COMPLETED' && selectedNode.value.masteryStatus !== 'COMPLETED') {
    openRecallGate()
    return
  }
  await confirmStatusDirect(status)
}

async function saveNodeNote() {
  if (!selectedNode.value) return
  savingNote.value = true
  try {
    await api.updateGraphNode(selectedNode.value.id, { noteMd: nodeNoteDraft.value })
    selectedNode.value.noteMd = nodeNoteDraft.value
    rebuildGraphData()
    message.success('考点复盘笔记已保存')
  } finally {
    savingNote.value = false
  }
}

function insertNoteSnippet(kind: 'TEMPLATE' | 'FORMULA' | 'TABLE' | 'CODE') {
  const title = selectedNode.value?.title || '本考点'
  const snippets: Record<typeof kind, string> = {
    TEMPLATE:
      `## ${title} · 核心复盘\n\n### 1. 底层逻辑与必背公式\n$$\n\\text{公式推导}\n$$\n\n### 2. 高频坑点（与易混概念区分）\n> ⚠️ 审题最易踩坑点：\n\n### 3. 解题通法 / 代码模板\n- 第一步：\n- 第二步：\n`,
    FORMULA: `\n$$\nEAT = \\dots\n$$\n`,
    TABLE: `\n| 方案/算法 | 时间复杂度 | 空间复杂度 | 关键限制 |\n| --- | --- | --- | --- |\n| 方案 A | $O(n\\log n)$ | $O(1)$ |  |\n`,
    CODE: `\n\`\`\`c\n// 408 算法/伪代码模板\n\n\`\`\`\n`
  }
  const prefix = nodeNoteDraft.value && !nodeNoteDraft.value.endsWith('\n') ? '\n' : ''
  nodeNoteDraft.value += prefix + snippets[kind]
  noteEditing.value = true
}

function askAgentDraftNote() {
  if (!selectedNode.value) return
  const n = selectedNode.value
  agentStore.openWithFocus(
    'CS408',
    {
      nodeId: n.id,
      subject: n.subject,
      title: n.title,
      tags: n.summaryTags,
      currentNote: nodeNoteDraft.value
    },
    `请帮我结合历年真题考情，为 408 考点「${n.title}」完善或补充 Markdown 笔记（含核心公式、大题套路与易错坑点）`
  )
}

async function addSummaryTag() {
  if (!selectedNode.value) return
  const raw = newTagInput.value.trim()
  if (!raw) {
    addingTag.value = false
    return
  }
  const next = Array.from(new Set([...(selectedNode.value.summaryTags || []), raw]))
  await api.updateGraphNode(selectedNode.value.id, { summaryTags: next })
  selectedNode.value.summaryTags = next
  newTagInput.value = ''
  addingTag.value = false
  rebuildGraphData()
  message.success(`已添加考点标签「${raw}」`)
}

async function removeSummaryTag(tag: string) {
  if (!selectedNode.value) return
  const next = (selectedNode.value.summaryTags || []).filter((t) => t !== tag)
  await api.updateGraphNode(selectedNode.value.id, { summaryTags: next })
  selectedNode.value.summaryTags = next
  rebuildGraphData()
}

const nodeNoteDirty = computed(() => {
  if (!selectedNode.value) return false
  return (selectedNode.value.noteMd || '') !== nodeNoteDraft.value
})

const active408QuizCard = computed(() =>
  due408Queue.value.length > 0 && quizIdx.value < due408Queue.value.length ? due408Queue.value[quizIdx.value] : null
)

async function submitConceptCard() {
  if (!selectedNode.value) return
  if (!conceptForm.value.question.trim() || !conceptForm.value.answer.trim()) {
    message.warning('请填写抽背问题与参考答案')
    return
  }
  creatingConcept.value = true
  try {
    await api.createConceptCard({
      nodeCode: selectedNode.value.nodeCode,
      nodeTitle: selectedNode.value.title,
      subject: selectedNode.value.subject,
      question: conceptForm.value.question.trim(),
      answer: conceptForm.value.answer.trim(),
      hint: conceptForm.value.hint.trim()
    })
    conceptForm.value = { question: '', answer: '', hint: '' }
    await Promise.all([loadSelectedNodeCards(), load408Meta()])
    message.success('已加入 408 FSRS 记忆队列')
  } finally {
    creatingConcept.value = false
  }
}

async function extractCardsFromNote() {
  if (!selectedNode.value) return
  const node = selectedNode.value
  const raw = (nodeNoteDraft.value || node.noteMd || '').trim()
  if (!raw) {
    message.warning('当前节点暂无笔记，请先编写笔记或让 AI 整理')
    return
  }
  extractingFromNote.value = true
  try {
    const sections = raw
      .split(/\n(?=###?\s+)/)
      .map((s) => s.trim())
      .filter((s) => s.length > 18)
    const pairs: { q: string; a: string }[] = []
    for (const sec of sections) {
      if (pairs.length >= 2) break
      const lines = sec.split('\n')
      const heading = lines[0].replace(/^#+\s*/, '').replace(/\*\*/g, '').trim()
      const body = lines.slice(1).join('\n').trim()
      if (heading && body) {
        pairs.push({
          q: `【${node.title}】${heading}（请默写核心结论 / 公式 / 坑点）`,
          a: body.slice(0, 420)
        })
      }
    }
    if (pairs.length === 0) {
      pairs.push({
        q: `【${node.title}】核心机理、必背公式与高频审题坑点是什么？`,
        a: raw.slice(0, 450)
      })
    }
    const existingQs = new Set(nodeCards.value.map((c) => (c.frontPayload.question || '').trim()))
    let created = 0
    for (const p of pairs) {
      if (existingQs.has(p.q)) continue
      await api.createConceptCard({
        nodeCode: node.nodeCode,
        nodeTitle: node.title,
        subject: node.subject,
        question: p.q,
        answer: p.a,
        hint: (node.summaryTags || []).slice(0, 4).join(' · ')
      })
      created++
    }
    await Promise.all([loadSelectedNodeCards(), load408Meta()])
    inspectorTab.value = 'FSRS'
    message.success(created > 0 ? `已从考情笔记抽出 ${created} 张 FSRS 抽背卡` : '该节点抽背卡已存在，无需重复生成')
  } finally {
    extractingFromNote.value = false
  }
}

function open408Quiz() {
  quizIdx.value = 0
  quizFlipped.value = false
  show408QuizModal.value = true
}

async function rate408Card(rating: number) {
  if (!active408QuizCard.value) return
  if (!quizFlipped.value) {
    quizFlipped.value = true
    return
  }
  await api.reviewCard(active408QuizCard.value.id, rating, false)
  quizIdx.value++
  quizFlipped.value = false
  await Promise.all([load408Meta(), loadSelectedNodeCards()])
}

watch(
  selectedNode,
  (node) => {
    nodeNoteDraft.value = node?.noteMd || ''
    noteEditing.value = !(node?.noteMd && node.noteMd.trim())
    addingTag.value = false
    void loadSelectedNodeCards()
  },
  { immediate: true }
)

useHotkeys((e) => {
  if (show408QuizModal.value) {
    if (e.key === 'Escape') {
      show408QuizModal.value = false
      return
    }
    if (!active408QuizCard.value) return
    if (e.code === 'Space') {
      e.preventDefault()
      quizFlipped.value = !quizFlipped.value
    } else if (['1', '2', '3', '4'].includes(e.key)) {
      void rate408Card(Number(e.key))
    }
    return
  }
  if ((e.ctrlKey || e.metaKey) && (e.key === 's' || e.key === 'S')) {
    if ((inspectorTab.value === 'NOTES' || showSplitNoteModal.value) && selectedNode.value) {
      e.preventDefault()
      void saveNodeNote()
    }
  }
})

async function submitNewNode() {
  if (!newNodeForm.value.title.trim()) {
    message.warning('请输入知识点名称')
    return
  }
  const tags = newNodeForm.value.tagsText
    .split(/[,，\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)
  const created = await api.createGraphNode({
    subject: newNodeForm.value.subject,
    title: newNodeForm.value.title.trim(),
    summaryTags: tags,
    posX: Math.round((Math.random() - 0.5) * 200),
    posY: Math.round((Math.random() - 0.5) * 180)
  })
  showNodeModal.value = false
  newNodeForm.value = { subject: 'DS', title: '', tagsText: '' }
  selectedNodeId.value = created.id
  await loadGraph()
  setTimeout(() => focusNodeById(created.id), 300)
  message.success(`已新增节点「${created.title}」`)
}

async function submitNewEdge() {
  if (!newEdgeForm.value.sourceNodeId || !newEdgeForm.value.targetNodeId) {
    message.warning('请选择起止节点')
    return
  }
  await api.createGraphEdge({
    sourceNodeId: newEdgeForm.value.sourceNodeId,
    targetNodeId: newEdgeForm.value.targetNodeId,
    relationType: newEdgeForm.value.relationType,
    description: newEdgeForm.value.description
  })
  showEdgeModal.value = false
  newEdgeForm.value = { sourceNodeId: null, targetNodeId: null, relationType: 'SHARED_MECHANISM', description: '' }
  await loadGraph()
  message.success('已建立知识点双链')
}

async function removeEdge(edgeId: number) {
  await api.deleteGraphEdge(edgeId)
  await loadGraph()
  message.info('已移除该条关联边')
}

function askAgentAboutNode() {
  if (!selectedNode.value) return
  const n = selectedNode.value
  const links = relatedEdges.value.map(
    (r) => `${r.isOutgoing ? '→' : '←'} [${r.other?.subject}] ${r.other?.title}（${r.edge.description}）`
  )
  agentStore.openWithFocus(
    'CS408',
    {
      nodeId: n.id,
      subject: n.subject,
      title: n.title,
      masteryStatus: n.masteryStatus,
      tags: n.summaryTags,
      crossLinks: links,
      noteMd: nodeNoteDraft.value
    },
    `408 节点：${subjectMeta[n.subject]?.name} · ${n.title}`
  )
}

watch(subjectFilter, () => {
  rebuildGraphData()
  setTimeout(() => fg?.zoomToFit(450, 60), 250)
})

function onExternalNodeNoteUpdated(ev: Event) {
  const detail = (ev as CustomEvent<{ nodeId?: number; noteMd?: string }>).detail
  void loadGraph().then(() => {
    if (detail?.nodeId && selectedNode.value?.id === detail.nodeId) {
      nodeNoteDraft.value = selectedNode.value.noteMd || detail.noteMd || ''
    }
  })
}

onMounted(() => {
  void loadGraph()
  window.addEventListener('boya:graph-note-updated', onExternalNodeNoteUpdated)
})

onUnmounted(() => {
  window.removeEventListener('boya:graph-note-updated', onExternalNodeNoteUpdated)
  resizeObserver?.disconnect()
  fg?._destructor()
  fg = null
})
</script>

<template>
  <div class="graph-page">
    <!-- 顶部筛选、搜索与操作栏 -->
    <header class="boya-card graph-toolbar">
      <div class="tb-left">
        <div class="tb-title">
          <Network :size="17" color="#2dd4bf" />
          <span>408 星云知识图谱</span>
        </div>

        <div class="subj-filters">
          <button class="f-pill" :class="{ active: subjectFilter === 'ALL' }" @click="subjectFilter = 'ALL'">
            全科星云
          </button>
          <button
            v-for="(meta, code) in subjectMeta"
            :key="code"
            class="f-pill"
            :class="{ active: subjectFilter === code }"
            @click="subjectFilter = code as Cs408Subject"
          >
            <i class="dot" :style="{ background: meta.color }" />
            <span>{{ meta.name }}</span>
            <span v-if="graphData?.stats[code]" class="boya-mono stat-num">
              {{ graphData.stats[code].completed }}/{{ graphData.stats[code].total }}
            </span>
          </button>
        </div>
      </div>

      <div class="tb-actions">
        <n-input
          v-model:value="searchQuery"
          size="small"
          placeholder="搜索节点或考点，Enter 飞镜定位..."
          style="width: 210px"
          @keydown.enter="handleSearchEnter"
        >
          <template #prefix><Search :size="13" style="opacity: 0.65" /></template>
        </n-input>
        <n-button
          size="small"
          :type="due408Queue.length > 0 ? 'primary' : 'default'"
          :secondary="due408Queue.length > 0"
          @click="open408Quiz"
        >
          <template #icon><Layers :size="14" /></template>
          408 抽背 ({{ due408Queue.length }})
        </n-button>
        <n-button size="small" secondary @click="showNodeModal = true">
          <template #icon><Plus :size="14" /></template>
          新增节点
        </n-button>
        <n-button size="small" secondary @click="showEdgeModal = true">
          <template #icon><Link2 :size="14" /></template>
          建立双链
        </n-button>
      </div>
    </header>

    <!-- 主体：左侧 Obsidian 物理力导向画布 + 右侧节点检视抽屉 -->
    <div class="graph-workspace">
      <section class="boya-card canvas-card">
        <div ref="canvasHostRef" class="force-canvas-host" />

        <!-- 左上角 Math Academy 下一跳推荐浮条 -->
        <div v-if="recommendations.length" class="canvas-rec-bar">
          <span class="rec-kicker">推荐下一跳</span>
          <button
            v-for="rec in recommendations"
            :key="rec.id"
            type="button"
            class="rec-chip"
            :title="rec.reason"
            @click="focusNodeById(rec.id)"
          >
            <span class="boya-mono" :style="{ color: subjectMeta[rec.subject as Cs408Subject]?.color }">
              {{ rec.subject }}
            </span>
            <span>{{ rec.title }}</span>
          </button>
        </div>

        <!-- 画布右上角极简控制浮钮 -->
        <div class="canvas-float-controls">
          <button class="float-btn" @click="resetCamera" title="全景居中适应画布">
            <Compass :size="14" />
            <span>全景居中</span>
          </button>
          <button class="float-btn" @click="reheatPhysics" title="重新激活物理弹性布局">
            <RotateCcw :size="13" />
            <span>重排星云</span>
          </button>
        </div>

        <!-- 悬停跨科连线浮条 -->
        <div v-if="hoveredLinkInfo" class="link-toast">
          {{ hoveredLinkInfo }}
        </div>

        <div class="canvas-legend">
          <span><i class="lg-dot" style="background: #2dd4bf" />实心 = 已掌握</span>
          <span><i class="lg-dot" style="background: rgba(45,212,191,0.45)" />半透 = 学习中</span>
          <span><i class="lg-dot" style="background: #5eead4" />右下青点 = 含考情笔记</span>
          <span><i class="lg-line" />流光连线 = 跨科综合桥</span>
        </div>
      </section>

      <aside class="boya-card inspector-card" v-if="selectedNode">
        <div class="ins-top">
          <span class="subj-badge" :style="{ color: subjectMeta[selectedNode.subject]?.color }">
            {{ subjectMeta[selectedNode.subject]?.name }} · {{ selectedNode.nodeCode }}
          </span>
          <n-tag size="small" :type="statusMeta[selectedNode.masteryStatus].type" :bordered="false">
            {{ statusMeta[selectedNode.masteryStatus].label }}
          </n-tag>
        </div>

        <h2 class="ins-title">{{ selectedNode.title }}</h2>

        <div class="status-switcher">
          <button
            v-for="(meta, st) in statusMeta"
            :key="st"
            class="st-btn"
            :class="{ active: selectedNode.masteryStatus === st }"
            @click="setStatus(st as MasteryStatus)"
          >
            {{ meta.label }}
          </button>
        </div>

        <!-- 极简三 Tab：考情与笔记（默认展示）/ 考点与双链 / 抽背卡 -->
        <div class="ins-tabs">
          <button class="ins-tab" :class="{ active: inspectorTab === 'NOTES' }" @click="inspectorTab = 'NOTES'">
            <FileText :size="12" />
            <span>笔记{{ nodeNoteDirty ? '*' : '' }}</span>
          </button>
          <button class="ins-tab" :class="{ active: inspectorTab === 'LINKS' }" @click="inspectorTab = 'LINKS'">
            双链 ({{ relatedEdges.length }})
          </button>
          <button class="ins-tab" :class="{ active: inspectorTab === 'FSRS' }" @click="inspectorTab = 'FSRS'">
            <Layers :size="12" />
            <span>抽背卡 ({{ nodeCards.length }})</span>
          </button>
        </div>

        <!-- Tab 1: 考点与双链 -->
        <div v-show="inspectorTab === 'LINKS'" class="tab-scroll">
          <div class="ins-section">
            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 6px">
              <div class="ins-label" style="margin-bottom: 0">高频考点标签</div>
              <n-button v-if="!addingTag" size="tiny" quaternary @click="addingTag = true">+ 加考点</n-button>
            </div>
            <div class="tag-wrap">
              <span v-for="t in selectedNode.summaryTags || []" :key="t" class="exam-tag">
                <span>{{ t }}</span>
                <X :size="11" class="tag-x" @click="removeSummaryTag(t)" />
              </span>
              <div v-if="addingTag" style="display: inline-flex; gap: 4px; align-items: center">
                <n-input
                  v-model:value="newTagInput"
                  size="tiny"
                  placeholder="新考点名..."
                  style="width: 110px"
                  @keydown.enter="addSummaryTag"
                />
                <n-button size="tiny" type="primary" @click="addSummaryTag">加</n-button>
                <n-button size="tiny" quaternary @click="addingTag = false">取消</n-button>
              </div>
            </div>
          </div>

          <div class="ins-section links-section">
            <div class="ins-label">关联双链（{{ relatedEdges.length }}）</div>
            <div v-if="relatedEdges.length === 0" class="empty-links">暂无双链，可点击右上角「建立双链」补充。</div>
            <div v-else class="edge-list">
              <div
                v-for="item in relatedEdges"
                :key="item.edge.id"
                class="edge-item"
                @click="item.other && focusNodeById(item.other.id)"
              >
                <div class="edge-head">
                  <span class="edge-rel">{{ item.isOutgoing ? '→' : '←' }} {{ relationLabels[item.edge.relationType] }}</span>
                  <span class="edge-target" :style="{ color: subjectMeta[item.other!.subject]?.color }">
                    {{ item.other?.title }}
                  </span>
                  <Trash2
                    :size="12"
                    class="edge-del"
                    @click.stop="removeEdge(item.edge.id)"
                  />
                </div>
                <div class="edge-desc">{{ item.edge.description }}</div>
              </div>
            </div>
          </div>
        </div>

        <!-- Tab 2: 专属复盘笔记（Markdown + KaTeX 公式渲染 + 宽屏双栏） -->
        <div v-show="inspectorTab === 'NOTES'" class="tab-scroll note-tab">
          <div class="note-toolbar">
            <div class="nt-left">
              <button class="nt-btn" :class="{ active: !noteEditing }" @click="noteEditing = false">
                <Eye :size="12" />
                <span>渲染预览</span>
              </button>
              <button class="nt-btn" :class="{ active: noteEditing }" @click="noteEditing = true">
                <Edit3 :size="12" />
                <span>编辑源码</span>
              </button>
            </div>
            <div class="nt-right">
              <n-button size="tiny" quaternary type="primary" title="15秒闭卷提取自检" @click="openRecallGate">
                <template #icon><BrainCircuit :size="12" /></template>
                闭卷自检
              </n-button>
              <n-button size="tiny" quaternary title="套用 408 复盘骨架" @click="insertNoteSnippet('TEMPLATE')">
                模板
              </n-button>
              <n-button size="tiny" quaternary title="全屏双栏对照编撰" @click="showSplitNoteModal = true">
                <template #icon><Maximize2 :size="12" /></template>
                双栏
              </n-button>
            </div>
          </div>

          <div
            v-if="!noteEditing"
            class="note-preview-box"
            title="双击即可切换编辑"
            @dblclick="noteEditing = true"
          >
            <MarkdownView
              v-if="nodeNoteDraft.trim()"
              :content="nodeNoteDraft"
            />
            <div v-else class="note-empty-cta">
              <p>该考点还没有沉淀笔记。支持 Markdown 表格、代码块与 `$...$` / `$$...$$` 数学公式。</p>
              <div style="display: flex; gap: 8px; flex-wrap: wrap; justify-content: center">
                <n-button size="tiny" type="primary" secondary @click="insertNoteSnippet('TEMPLATE')">
                  套用 408 复盘模板
                </n-button>
                <n-button size="tiny" secondary @click="askAgentDraftNote">
                  <template #icon><Sparkles :size="12" /></template>
                  让助教生成笔记草稿
                </n-button>
              </div>
            </div>
          </div>

          <n-input
            v-else
            v-model:value="nodeNoteDraft"
            type="textarea"
            class="note-textarea"
            :autosize="{ minRows: 9, maxRows: 15 }"
            placeholder="支持 Markdown + $公式$ 写法，例如：$EAT = TLB + 2 \\times Mem$。按 Ctrl+S 快速保存..."
          />

          <div class="note-actions">
            <span style="font-size: 11px; color: var(--text-secondary)">
              {{ nodeNoteDirty ? '有未保存修改 (Ctrl+S)' : '已同步本地库' }}
            </span>
            <div style="display: flex; gap: 6px">
              <n-button size="tiny" quaternary @click="askAgentDraftNote">
                <template #icon><Sparkles :size="12" /></template>
                AI 整理
              </n-button>
              <n-button size="small" type="primary" :loading="savingNote" @click="saveNodeNote">
                <template #icon><Save :size="13" /></template>
                保存笔记
              </n-button>
            </div>
          </div>
        </div>

        <!-- Tab 3: 本节点 FSRS 考点抽背卡 -->
        <div v-show="inspectorTab === 'FSRS'" class="tab-scroll fsrs-tab">
          <div style="display: flex; justify-content: space-between; align-items: center; gap: 6px">
            <span class="ins-label" style="margin-bottom: 0">节点记忆卡片</span>
            <n-button size="tiny" type="primary" secondary :loading="extractingFromNote" @click="extractCardsFromNote">
              <template #icon><Sparkles :size="12" /></template>
              从笔记抽 2 张卡
            </n-button>
          </div>

          <div class="cc-form">
            <n-input v-model:value="conceptForm.question" size="small" placeholder="抽背问题（如：TLB 命中 vs 快表缺失的 EAT 计算？）" />
            <n-input
              v-model:value="conceptForm.answer"
              type="textarea"
              size="small"
              :autosize="{ minRows: 2, maxRows: 4 }"
              placeholder="参考答案 / 公式推导（支持精简要点）"
            />
            <div style="display: flex; gap: 6px; align-items: center">
              <n-input v-model:value="conceptForm.hint" size="small" placeholder="口诀/提示（可选）" style="flex: 1" />
              <n-button size="small" type="primary" :loading="creatingConcept" @click="submitConceptCard">
                加入 FSRS
              </n-button>
            </div>
          </div>

          <div v-if="nodeCards.length === 0" class="empty-links">
            本节点尚无 FSRS 抽背卡，点击上方按钮即可从考情笔记一键抽卡。
          </div>
          <div v-else class="cc-list">
            <div v-for="c in nodeCards" :key="c.id" class="cc-item">
              <div class="cc-q">{{ c.frontPayload.question }}</div>
              <div class="cc-meta boya-mono">
                <n-tag size="tiny" :bordered="false" type="info">{{ c.state }}</n-tag>
                <span>S: {{ (c.stability ?? 0).toFixed(1) }}d</span>
                <span>Reps: {{ c.reps }}</span>
              </div>
            </div>
          </div>
        </div>

        <n-button type="primary" block @click="askAgentAboutNode">
          <template #icon><Sparkles :size="15" /></template>
          让 BoyaAgent 跨科串联精讲此节点
        </n-button>
      </aside>
    </div>

    <!-- Obsidian 式宽屏双栏 Markdown + KaTeX 编撰弹窗 -->
    <n-modal
      v-model:show="showSplitNoteModal"
      preset="card"
      :title="`专属复盘笔记 · ${selectedNode?.title || ''}`"
      style="width: 960px; max-width: 95vw"
    >
      <div class="split-toolbar">
        <div style="display: flex; gap: 6px; flex-wrap: wrap">
          <n-button size="tiny" secondary @click="insertNoteSnippet('TEMPLATE')">插入复盘骨架</n-button>
          <n-button size="tiny" secondary @click="insertNoteSnippet('FORMULA')">$$ 公式块</n-button>
          <n-button size="tiny" secondary @click="insertNoteSnippet('TABLE')">对比表格</n-button>
          <n-button size="tiny" secondary @click="insertNoteSnippet('CODE')">C 代码块</n-button>
        </div>
        <span style="font-size: 11.5px; color: var(--text-secondary)">
          支持 GFM 表格与 KaTeX（$...$ / $$...$$） · 按 Ctrl+S 保存
        </span>
      </div>
      <div class="split-editor-grid">
        <n-input
          v-model:value="nodeNoteDraft"
          type="textarea"
          style="height: 460px"
          :input-props="{ style: 'height: 448px; font-family: ui-monospace, monospace; font-size: 13px;' }"
          placeholder="在此输入 Markdown + 公式笔记..."
        />
        <div class="split-preview-pane">
          <MarkdownView :content="nodeNoteDraft" empty-text="右侧实时渲染预览区（输入公式如 $O(n\\log n)$ 查看效果）" />
        </div>
      </div>
      <template #footer>
        <div style="display: flex; justify-content: space-between; align-items: center">
          <span style="font-size: 12px; color: var(--text-secondary)">
            {{ nodeNoteDirty ? '有未保存更改' : '已与数据库同步' }}
          </span>
          <div style="display: flex; gap: 8px">
            <n-button @click="showSplitNoteModal = false">关闭</n-button>
            <n-button type="primary" :loading="savingNote" @click="saveNodeNote">
              <template #icon><Save :size="14" /></template>
              保存笔记 (Ctrl+S)
            </n-button>
          </div>
        </div>
      </template>
    </n-modal>

    <!-- 95分升华：15秒闭卷自检通关弹窗（防流畅度错觉） -->
    <n-modal
      v-model:show="showRecallModal"
      preset="card"
      :title="`15 秒闭卷提取通关 · ${selectedNode?.title || ''}`"
      style="width: 720px; max-width: 94vw"
    >
      <div v-if="!recallRevealed" class="recall-blind-box">
        <div class="rb-tip">
          <BrainCircuit :size="18" color="#2dd4bf" />
          <span>防流畅度错觉：先别看笔记！尝试在脑中或草稿纸上口述以下三问，再点开核对：</span>
        </div>

        <ol class="rb-prompts">
          <li>本节核心公式或核心机理是什么？（如复杂度边界、计算式、状态条件）</li>
          <li>与跨科节点有哪些联动或对比？（{{ relatedEdges.slice(0, 3).map((r) => r.other?.title).join(' / ') || '结合上下游机理' }}）</li>
          <li>最容易失分的审题坑点是什么？</li>
        </ol>

        <div v-if="selectedNode?.summaryTags?.length" class="tag-wrap" style="margin-top: 6px">
          <span style="font-size: 11.5px; color: var(--text-secondary); margin-right: 4px">考点提示：</span>
          <span v-for="t in selectedNode.summaryTags" :key="t" class="exam-tag">{{ t }}</span>
        </div>

        <div class="rb-cta-row">
          <n-button type="primary" size="large" @click="recallRevealed = true">
            <template #icon><Eye :size="15" /></template>
            回忆完了，翻开考情笔记核对
          </n-button>
        </div>
      </div>

      <div v-else class="recall-check-box">
        <div class="recall-note-scroll">
          <MarkdownView :content="nodeNoteDraft" empty-text="该节点暂未编写笔记" />
        </div>
      </div>

      <template #footer>
        <div style="display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 8px">
          <n-button size="tiny" quaternary @click="confirmStatusDirect('COMPLETED')">
            跳过自检直接标为已掌握
          </n-button>
          <div style="display: flex; gap: 8px">
            <n-button type="warning" secondary @click="confirmStatusDirect('LEARNING')">
              卡壳了，留作学习中
            </n-button>
            <n-button type="primary" @click="confirmStatusDirect('COMPLETED')">
              ✓ 闭卷过关，点亮已掌握
            </n-button>
          </div>
        </div>
      </template>
    </n-modal>

    <!-- 新增节点弹窗 -->
    <n-modal v-model:show="showNodeModal" preset="card" title="新增 408 知识点节点" style="width: 440px">
      <n-form label-placement="top">
        <n-form-item label="所属学科">
          <n-select
            v-model:value="newNodeForm.subject"
            :options="[
              { label: '数据结构 (DS)', value: 'DS' },
              { label: '计组原理 (CO)', value: 'CO' },
              { label: '操作系统 (OS)', value: 'OS' },
              { label: '计算机网络 (CN)', value: 'CN' }
            ]"
          />
        </n-form-item>
        <n-form-item label="知识点名称">
          <n-input v-model:value="newNodeForm.title" placeholder="例如：红黑树删除调整 / 虚拟局域网 VLAN" />
        </n-form-item>
        <n-form-item label="考点标签（逗号或空格分隔）">
          <n-input v-model:value="newNodeForm.tagsText" placeholder="例如：时间复杂度, 真题大题" />
        </n-form-item>
      </n-form>
      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showNodeModal = false">取消</n-button>
          <n-button type="primary" @click="submitNewNode">创建节点</n-button>
        </div>
      </template>
    </n-modal>

    <!-- 建立双链弹窗 -->
    <n-modal v-model:show="showEdgeModal" preset="card" title="建立知识点跨科双链" style="width: 460px">
      <n-form label-placement="top">
        <n-form-item label="起始节点">
          <n-select v-model:value="newEdgeForm.sourceNodeId" filterable :options="nodeOptions" />
        </n-form-item>
        <n-form-item label="目标节点">
          <n-select v-model:value="newEdgeForm.targetNodeId" filterable :options="nodeOptions" />
        </n-form-item>
        <n-form-item label="关联类型">
          <n-select
            v-model:value="newEdgeForm.relationType"
            :options="[
              { label: '底层同构 (SHARED_MECHANISM)', value: 'SHARED_MECHANISM' },
              { label: '前置基础 (PREREQUISITE)', value: 'PREREQUISITE' },
              { label: '跨科类比 (ANALOGY)', value: 'ANALOGY' },
              { label: '延伸演化 (EXTENDS)', value: 'EXTENDS' }
            ]"
          />
        </n-form-item>
        <n-form-item label="关联说明">
          <n-input v-model:value="newEdgeForm.description" placeholder="一句话说清这两个知识点怎么串联考" />
        </n-form-item>
      </n-form>
      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showEdgeModal = false">取消</n-button>
          <n-button type="primary" @click="submitNewEdge">建立连线</n-button>
        </div>
      </template>
    </n-modal>

    <!-- 408 概念 FSRS 抽背弹窗 -->
    <n-modal
      v-model:show="show408QuizModal"
      preset="card"
      :title="`408 考点 FSRS 抽背（${due408Queue.length ? `${Math.min(quizIdx + 1, due408Queue.length)} / ${due408Queue.length}` : '0 / 0'}）`"
      style="width: 680px; max-width: 94vw"
    >
      <div v-if="!active408QuizCard" class="quiz-empty">
        <BrainCircuit :size="32" color="#2dd4bf" />
        <div style="font-size: 15px; font-weight: 600; color: #f8fafc">今日 408 到期抽背已全部清零！</div>
        <div style="font-size: 12.5px; color: var(--text-secondary)">
          在右侧任意 408 节点的「抽背卡」Tab 中，点击「从笔记抽 2 张卡」即可随时把难点转化为 FSRS 记忆卡。
        </div>
      </div>

      <div v-else class="quiz-box">
        <div class="quiz-head">
          <n-tag size="tiny" type="info" :bordered="false">
            {{ active408QuizCard.frontPayload.nodeTitle || active408QuizCard.subjectTag }}
          </n-tag>
          <span class="boya-mono" style="font-size: 11px; color: var(--text-secondary)">
            {{ active408QuizCard.state }} · S {{ (active408QuizCard.stability ?? 0).toFixed(1) }}d
          </span>
        </div>

        <div class="quiz-question">{{ active408QuizCard.frontPayload.question }}</div>

        <div v-if="active408QuizCard.backPayload.hint && !quizFlipped" class="quiz-hint">
          提示：{{ active408QuizCard.backPayload.hint }}
        </div>

        <div v-if="!quizFlipped" class="quiz-flip-row">
          <n-button type="primary" size="large" @click="quizFlipped = true">
            闭卷想好后再翻面 · Space
          </n-button>
        </div>

        <div v-else class="quiz-answer-box">
          <MarkdownView :content="active408QuizCard.backPayload.answer || ''" />
          <div class="quiz-rate-row">
            <n-button size="small" type="error" secondary @click="rate408Card(1)">
              1 重来 ({{ active408QuizCard.intervalPreviews[1] }})
            </n-button>
            <n-button size="small" type="warning" secondary @click="rate408Card(2)">
              2 困难 ({{ active408QuizCard.intervalPreviews[2] }})
            </n-button>
            <n-button size="small" type="primary" @click="rate408Card(3)">
              3 掌握 ({{ active408QuizCard.intervalPreviews[3] }})
            </n-button>
            <n-button size="small" type="success" secondary @click="rate408Card(4)">
              4 秒答 ({{ active408QuizCard.intervalPreviews[4] }})
            </n-button>
          </div>
        </div>
      </div>
    </n-modal>
  </div>
</template>

<style scoped>
.graph-page {
  height: calc(100vh - 92px);
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.graph-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 16px;
  flex-wrap: wrap;
  flex-shrink: 0;
}

.tb-left {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}

.tb-title {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 14px;
  font-weight: 600;
}

.subj-filters {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.f-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  border-radius: 999px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.55);
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.f-pill.active {
  border-color: #2dd4bf;
  color: #f8fafc;
  background: rgba(45, 212, 191, 0.14);
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.stat-num {
  font-size: 11px;
  opacity: 0.78;
}

.tb-actions {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}

.graph-workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 1fr 370px;
  gap: 14px;
}

.canvas-card {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 0;
  overflow: hidden;
  background:
    radial-gradient(circle at 35% 30%, rgba(45, 212, 191, 0.08), transparent 46%),
    radial-gradient(circle at 75% 70%, rgba(167, 139, 250, 0.07), transparent 48%),
    #080d14;
}

.force-canvas-host {
  flex: 1;
  min-height: 0;
  width: 100%;
  cursor: grab;
}

.canvas-float-controls {
  position: absolute;
  top: 12px;
  right: 12px;
  display: flex;
  gap: 6px;
  z-index: 4;
}

.float-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 999px;
  border: 1px solid rgba(148, 163, 184, 0.2);
  background: rgba(12, 18, 28, 0.78);
  color: #cbd5e1;
  font-size: 11.5px;
  cursor: pointer;
  backdrop-filter: blur(6px);
  transition: all 0.15s ease;
}

.float-btn:hover {
  border-color: #2dd4bf;
  color: #5eead4;
}

.link-toast {
  position: absolute;
  bottom: 42px;
  left: 50%;
  transform: translateX(-50%);
  padding: 6px 14px;
  border-radius: 999px;
  background: rgba(15, 23, 34, 0.92);
  border: 1px solid rgba(45, 212, 191, 0.45);
  color: #e2e8f0;
  font-size: 12px;
  pointer-events: none;
  z-index: 5;
  white-space: nowrap;
  max-width: 90%;
  overflow: hidden;
  text-overflow: ellipsis;
}

.canvas-legend {
  padding: 8px 14px;
  border-top: 1px solid var(--border-subtle);
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
  font-size: 11px;
  color: var(--text-secondary);
  align-items: center;
  flex-shrink: 0;
}

.lg-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 5px;
}

.lg-line {
  display: inline-block;
  width: 14px;
  height: 2px;
  background: #2dd4bf;
  vertical-align: middle;
  margin-right: 5px;
}

.inspector-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 18px;
  min-height: 0;
  overflow: hidden;
}

.ins-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.subj-badge {
  font-size: 11.5px;
  font-weight: 600;
}

.ins-title {
  margin: 0;
  font-size: 18px;
  color: #f8fafc;
}

.status-switcher {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 6px;
}

.st-btn {
  padding: 7px 0;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.55);
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.st-btn.active {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.16);
  color: #5eead4;
  font-weight: 600;
}

.ins-label {
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 8px;
}

.tag-wrap {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.exam-tag {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  padding: 3px 9px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.1);
  border: 1px solid var(--border-subtle);
  color: #e2e8f0;
}

.tag-x {
  cursor: pointer;
  opacity: 0.55;
}

.tag-x:hover {
  opacity: 1;
  color: #fb7185;
}

.links-section {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.empty-links {
  font-size: 12px;
  color: var(--text-secondary);
}

.edge-list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.edge-item {
  padding: 9px 11px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.55);
  border: 1px solid var(--border-subtle);
  cursor: pointer;
  transition: border-color 0.15s ease;
}

.edge-item:hover {
  border-color: rgba(45, 212, 191, 0.5);
}

.edge-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.edge-rel {
  color: var(--text-secondary);
  font-size: 11px;
}

.edge-target {
  font-weight: 600;
}

.edge-del {
  margin-left: auto;
  color: var(--text-secondary);
  opacity: 0.6;
}

.edge-del:hover {
  color: #f87171;
  opacity: 1;
}

.edge-desc {
  margin-top: 4px;
  font-size: 11.5px;
  color: var(--text-secondary);
  line-height: 1.45;
}

.ins-tabs {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 4px;
  background: rgba(12, 17, 24, 0.72);
  padding: 4px;
  border-radius: 9px;
  border: 1px solid var(--border-subtle);
}

.ins-tab {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 5px 4px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--text-secondary);
  font-size: 11.5px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.ins-tab.active {
  background: rgba(45, 212, 191, 0.16);
  color: #5eead4;
  font-weight: 600;
}

.m-cnt {
  font-size: 10.5px;
  padding: 0 5px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.15);
}

.m-cnt.hot {
  background: rgba(244, 63, 94, 0.2);
  color: #fda4af;
}

.tab-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.note-actions {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.nm-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.nm-item {
  padding: 9px 10px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.65);
  border: 1px solid var(--border-subtle);
}

.nm-item.due {
  border-color: rgba(244, 63, 94, 0.35);
}

.nm-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: #f8fafc;
}

.nm-sol {
  margin: 5px 0 6px;
  font-size: 11.5px;
  color: #cbd5e1;
  line-height: 1.45;
  white-space: pre-wrap;
}

.nm-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 6px;
}

.note-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
}

.nt-left,
.nt-right {
  display: flex;
  align-items: center;
  gap: 4px;
}

.nt-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 8px;
  border-radius: 6px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.65);
  color: var(--text-secondary);
  font-size: 11.5px;
  cursor: pointer;
}

.nt-btn.active {
  border-color: rgba(45, 212, 191, 0.5);
  color: #5eead4;
  background: rgba(45, 212, 191, 0.14);
}

.note-preview-box {
  flex: 1;
  min-height: 180px;
  overflow-y: auto;
  padding: 10px 12px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.65);
  border: 1px solid var(--border-subtle);
  cursor: text;
}

.note-empty-cta {
  padding: 20px 10px;
  text-align: center;
  color: var(--text-secondary);
  font-size: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.nm-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 4px;
}

.nm-meta-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 5px;
}

.nm-detail-box {
  margin-top: 8px;
  padding: 8px 10px;
  border-radius: 7px;
  background: rgba(8, 13, 20, 0.72);
  border: 1px dashed var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.nm-sub-lbl {
  font-size: 10.5px;
  color: #5eead4;
  margin-bottom: 3px;
}

.split-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 10px;
  flex-wrap: wrap;
  gap: 8px;
}

.split-editor-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.split-preview-pane {
  height: 460px;
  overflow-y: auto;
  padding: 12px 14px;
  border-radius: 8px;
  background: rgba(12, 17, 24, 0.78);
  border: 1px solid var(--border-subtle);
}

.attach-list {
  max-height: 360px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.attach-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 11px;
  border-radius: 8px;
  background: rgba(12, 17, 24, 0.65);
  border: 1px solid var(--border-subtle);
  cursor: pointer;
}

.attach-row.selected {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.1);
}

.recall-blind-box {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 6px 2px;
}

.rb-tip {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  color: #5eead4;
  font-weight: 500;
}

.rb-prompts {
  margin: 0;
  padding: 12px 14px 12px 30px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.72);
  border: 1px dashed rgba(45, 212, 191, 0.32);
  color: #e2e8f0;
  font-size: 13px;
  line-height: 1.75;
}

.rb-cta-row {
  display: flex;
  justify-content: center;
  padding-top: 6px;
}

.recall-note-scroll {
  max-height: 430px;
  overflow-y: auto;
  padding: 12px 14px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.72);
  border: 1px solid var(--border-subtle);
}

@media (max-width: 1080px) {
  .graph-page {
    height: auto;
    min-height: calc(100vh - 92px);
  }
  .graph-workspace {
    grid-template-columns: 1fr;
  }
  .force-canvas-host {
    min-height: 460px;
  }
}

.canvas-rec-bar {
  position: absolute;
  top: 12px;
  left: 12px;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  z-index: 5;
}

.rec-kicker {
  font-size: 11px;
  font-weight: 600;
  color: #5eead4;
  padding: 4px 8px;
  border-radius: 999px;
  background: rgba(10, 15, 25, 0.78);
  border: 1px solid rgba(45, 212, 191, 0.25);
  backdrop-filter: blur(8px);
}

.rec-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid rgba(148, 163, 184, 0.22);
  background: rgba(10, 15, 25, 0.78);
  color: #e2e8f0;
  font-size: 11.5px;
  cursor: pointer;
  backdrop-filter: blur(8px);
  transition: all 0.15s ease;
}

.rec-chip:hover {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.14);
}

.fsrs-tab {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.cc-form {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 10px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.56);
  border: 1px solid var(--border-subtle);
}

.cc-list {
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.cc-item {
  padding: 9px 10px;
  border-radius: 8px;
  background: rgba(15, 23, 42, 0.55);
  border: 1px solid rgba(148, 163, 184, 0.12);
}

.cc-q {
  font-size: 12.5px;
  color: #f1f5f9;
  line-height: 1.45;
}

.cc-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 5px;
  font-size: 11px;
  color: var(--text-secondary);
}

.quiz-empty {
  text-align: center;
  padding: 28px 16px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.quiz-box {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.quiz-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.quiz-question {
  font-size: 17px;
  font-weight: 600;
  color: #f8fafc;
  line-height: 1.55;
  padding: 14px 16px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.72);
  border-left: 3px solid #2dd4bf;
}

.quiz-hint {
  font-size: 12.5px;
  color: #fde68a;
}

.quiz-flip-row {
  display: flex;
  justify-content: center;
  padding: 8px 0;
}

.quiz-answer-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.6);
  border: 1px solid var(--border-subtle);
}

.quiz-rate-row {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
