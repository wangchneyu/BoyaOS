<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import ForceGraph, { type LinkObject, type NodeObject } from 'force-graph'
import { useMessage } from 'naive-ui'
import { Compass, Link2, Network, Plus, RotateCcw, Search, Sparkles, Trash2 } from 'lucide-vue-next'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import type { Cs408Subject, GraphView, KnowledgeEdge, KnowledgeNode, MasteryStatus } from '@/types'

interface FGNode extends NodeObject {
  id: number
  subject: Cs408Subject
  nodeCode: string
  title: string
  masteryStatus: MasteryStatus
  summaryTags: string[]
  degree: number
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

const graphData = ref<GraphView | null>(null)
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

  // 四科宽敞环形初始分布，避免起手重叠
  const quadAnchor: Record<Cs408Subject, { cx: number; cy: number }> = {
    DS: { cx: -210, cy: -145 },
    CO: { cx: 210, cy: -145 },
    OS: { cx: -210, cy: 145 },
    CN: { cx: 210, cy: 145 }
  }

  const subjectIdxCounter: Record<string, number> = {}
  currentNodes = visibleNodes.map((n) => {
    const old = prevPos.get(n.id)
    const anc = quadAnchor[n.subject] || { cx: 0, cy: 0 }
    const k = subjectIdxCounter[n.subject] || 0
    subjectIdxCounter[n.subject] = k + 1
    const angle = (k / 7) * Math.PI * 2 + 0.4
    const radius = 85 + (k % 2) * 35
    return {
      id: n.id,
      subject: n.subject,
      nodeCode: n.nodeCode,
      title: n.title,
      masteryStatus: n.masteryStatus,
      summaryTags: n.summaryTags || [],
      degree: deg.get(n.id) || 1,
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

  // 强斥力 + 宽松边长 + 节点防碰撞排斥力（彻底告别重叠和死拽）
  const charge = instance.d3Force('charge') as { strength?: (v: number) => { distanceMax?: (d: number) => void } } | undefined
  charge?.strength?.(-340)?.distanceMax?.(340)
  const linkForce = instance.d3Force('link') as {
    distance?: (fn: (l: FGLink) => number) => { strength?: (v: number) => void }
  } | undefined
  linkForce?.distance?.((l: FGLink) => (l.isCross ? 165 : 105))?.strength?.(0.28)

  // 极轻度中心防飘散 + 强防重叠碰撞力（保证每个节点文字有充足呼吸空间）
  instance.d3Force('antiOverlap', (alpha: number) => {
    const minDist = 76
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

async function loadGraph() {
  graphData.value = await api.getGraph()
  if (selectedNodeId.value === null && graphData.value.nodes.length > 0) {
    const hub = graphData.value.nodes.find((n) => n.nodeCode === 'OS_VM') || graphData.value.nodes[0]
    selectedNodeId.value = hub.id
  }
  await nextTick()
  if (!fg) {
    initForceGraph()
  } else {
    rebuildGraphData()
  }
}

async function setStatus(status: MasteryStatus) {
  if (!selectedNode.value) return
  const updated = await api.updateGraphNode(selectedNode.value.id, { masteryStatus: status })
  await loadGraph()
  message.success(`已标记「${updated.title}」为 ${statusMeta[status].label}`)
}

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
      subject: n.subject,
      title: n.title,
      masteryStatus: n.masteryStatus,
      tags: n.summaryTags,
      crossLinks: links
    },
    `408 节点：${subjectMeta[n.subject]?.name} · ${n.title}`
  )
}

watch(subjectFilter, () => {
  rebuildGraphData()
  setTimeout(() => fg?.zoomToFit(450, 60), 250)
})

onMounted(() => {
  void loadGraph()
})

onUnmounted(() => {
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
          <span><i class="lg-dot" style="background: #2dd4bf" />实心光晕 = 已掌握</span>
          <span><i class="lg-dot" style="background: rgba(45,212,191,0.45)" />半透 = 学习中</span>
          <span><i class="lg-line" />流光连线 = 跨科综合高频桥</span>
          <span>支持直接拖拽节点体验物理牵引 · 悬停高亮邻居</span>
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

        <div class="ins-section" v-if="selectedNode.summaryTags?.length">
          <div class="ins-label">高频考点标签</div>
          <div class="tag-wrap">
            <span v-for="t in selectedNode.summaryTags" :key="t" class="exam-tag">{{ t }}</span>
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

        <n-button type="primary" block @click="askAgentAboutNode">
          <template #icon><Sparkles :size="15" /></template>
          让 BoyaAgent 跨科串联精讲此节点
        </n-button>
      </aside>
    </div>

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
  grid-template-columns: 1fr 340px;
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
  font-size: 11.5px;
  padding: 3px 9px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.1);
  border: 1px solid var(--border-subtle);
  color: #e2e8f0;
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
</style>
