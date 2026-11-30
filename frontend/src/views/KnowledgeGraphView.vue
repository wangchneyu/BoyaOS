<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { useMessage } from 'naive-ui'
import { Link2, Network, Plus, Sparkles, Trash2 } from 'lucide-vue-next'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import type { Cs408Subject, GraphView, KnowledgeEdge, KnowledgeNode, MasteryStatus } from '@/types'

const message = useMessage()
const agentStore = useAgentStore()

const graphData = ref<GraphView | null>(null)
const subjectFilter = ref<'ALL' | Cs408Subject>('ALL')
const selectedNodeId = ref<number | null>(null)
const chartRef = ref<HTMLElement | null>(null)
let chart: echarts.ECharts | null = null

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

const statusMeta: Record<MasteryStatus, { label: string; border: string; type: 'default' | 'warning' | 'success' }> = {
  NOT_STARTED: { label: '未开始', border: '#475569', type: 'default' },
  LEARNING: { label: '学习中', border: '#f59e0b', type: 'warning' },
  COMPLETED: { label: '已掌握', border: '#2dd4bf', type: 'success' }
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

async function loadGraph() {
  graphData.value = await api.getGraph()
  if (selectedNodeId.value === null && graphData.value.nodes.length > 0) {
    // 默认聚焦一个核心跨科枢纽节点
    const hub = graphData.value.nodes.find((n) => n.nodeCode === 'OS_VM') || graphData.value.nodes[0]
    selectedNodeId.value = hub.id
  }
  await nextTick()
  renderChart()
}

function renderChart() {
  if (!chartRef.value || !graphData.value) return
  if (!chart) {
    chart = echarts.init(chartRef.value)
    chart.on('click', (params: echarts.ECElementEvent) => {
      const data = params.data as { nodeId?: number } | null | undefined
      if (params.dataType === 'node' && data?.nodeId) {
        selectedNodeId.value = data.nodeId
      }
    })
  }

  const visibleNodes = graphData.value.nodes.filter(
    (n) => subjectFilter.value === 'ALL' || n.subject === subjectFilter.value
  )
  const visibleIds = new Set(visibleNodes.map((n) => n.id))
  const visibleEdges = graphData.value.edges.filter(
    (e) => visibleIds.has(e.sourceNodeId) && visibleIds.has(e.targetNodeId)
  )

  const echartsNodes = visibleNodes.map((n) => {
    const subjColor = subjectMeta[n.subject]?.color || '#2dd4bf'
    const isSelected = n.id === selectedNodeId.value
    const isCompleted = n.masteryStatus === 'COMPLETED'
    const isLearning = n.masteryStatus === 'LEARNING'
    return {
      id: String(n.id),
      nodeId: n.id,
      name: n.title,
      x: n.posX,
      y: n.posY,
      symbolSize: isSelected ? 40 : isCompleted ? 32 : isLearning ? 28 : 23,
      itemStyle: {
        color: isCompleted ? subjColor : isLearning ? `${subjColor}88` : '#162030',
        borderColor: isSelected ? '#ffffff' : subjColor,
        borderWidth: isSelected ? 3 : isCompleted ? 2.5 : 1.6,
        shadowBlur: isSelected ? 22 : isCompleted ? 14 : 6,
        shadowColor: subjColor
      },
      label: {
        show: true,
        position: 'bottom',
        color: isSelected ? '#f8fafc' : '#cbd5e1',
        fontSize: isSelected ? 12 : 11,
        fontWeight: isSelected ? 700 : 400
      },
      category: n.subject
    }
  })

  const echartsLinks = visibleEdges.map((e: KnowledgeEdge) => {
    const src = nodeById.value.get(e.sourceNodeId)
    const dst = nodeById.value.get(e.targetNodeId)
    const isCross = src && dst && src.subject !== dst.subject
    const touchesSelected =
      selectedNodeId.value !== null &&
      (e.sourceNodeId === selectedNodeId.value || e.targetNodeId === selectedNodeId.value)
    return {
      source: String(e.sourceNodeId),
      target: String(e.targetNodeId),
      value: `${relationLabels[e.relationType] || e.relationType}：${e.description}`,
      lineStyle: {
        color: touchesSelected ? '#5eead4' : isCross ? 'rgba(45, 212, 191, 0.45)' : 'rgba(148, 163, 184, 0.25)',
        width: touchesSelected ? 2.6 : isCross ? 1.8 : 1.1,
        type: isCross ? 'solid' : 'dashed',
        curveness: 0.14
      }
    }
  })

  chart.setOption({
    backgroundColor: 'transparent',
    tooltip: {
      trigger: 'item',
      backgroundColor: '#131b26',
      borderColor: '#2dd4bf55',
      textStyle: { color: '#e2e8f0', fontSize: 12 },
      formatter: (p: { dataType?: string; name?: string; value?: string }) => {
        if (p.dataType === 'edge') return p.value || ''
        return `<b>${p.name}</b><br/><span style="color:#94a3b8">点击节点查看详情与跨科关联</span>`
      }
    },
    series: [
      {
        type: 'graph',
        layout: 'none',
        roam: true,
        draggable: false,
        edgeSymbol: ['none', 'arrow'],
        edgeSymbolSize: [4, 7],
        emphasis: { focus: 'adjacency' },
        data: echartsNodes,
        links: echartsLinks
      }
    ]
  })
}

async function setStatus(status: MasteryStatus) {
  if (!selectedNode.value) return
  const updated = await api.updateGraphNode(selectedNode.value.id, { masteryStatus: status })
  if (graphData.value) {
    const idx = graphData.value.nodes.findIndex((n) => n.id === updated.id)
    if (idx >= 0) graphData.value.nodes[idx] = updated
  }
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
    posX: Math.round((Math.random() - 0.5) * 300),
    posY: Math.round((Math.random() - 0.5) * 260)
  })
  showNodeModal.value = false
  newNodeForm.value = { subject: 'DS', title: '', tagsText: '' }
  selectedNodeId.value = created.id
  await loadGraph()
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

function handleResize() {
  chart?.resize()
}

watch([subjectFilter, selectedNodeId], () => {
  renderChart()
})

onMounted(() => {
  void loadGraph()
  window.addEventListener('resize', handleResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
  chart?.dispose()
})
</script>

<template>
  <div class="graph-page">
    <!-- 顶部筛选与四科掌握度进度栏 -->
    <header class="boya-card graph-toolbar">
      <div class="tb-left">
        <div class="tb-title">
          <Network :size="17" color="#2dd4bf" />
          <span>408 跨科双链知识图谱</span>
        </div>

        <div class="subj-filters">
          <button class="f-pill" :class="{ active: subjectFilter === 'ALL' }" @click="subjectFilter = 'ALL'">
            全科全景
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

    <!-- 主体：左侧图谱画布 + 右侧节点检视抽屉 -->
    <div class="graph-workspace">
      <section class="boya-card canvas-card">
        <div ref="chartRef" class="echarts-canvas" />
        <div class="canvas-legend">
          <span><i class="lg-dot" style="background: #2dd4bf" />实心高亮 = 已掌握</span>
          <span><i class="lg-dot" style="background: rgba(45,212,191,0.45)" />半透 = 学习中</span>
          <span><i class="lg-line solid" />实线 = 跨科综合高频桥</span>
          <span>滚轮缩放 · 拖拽平移 · 点击节点检视</span>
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
              @click="item.other && (selectedNodeId = item.other.id)"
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
  min-height: calc(100vh - 92px);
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
}

.graph-workspace {
  flex: 1;
  display: grid;
  grid-template-columns: 1fr 340px;
  gap: 14px;
  min-height: 540px;
}

.canvas-card {
  position: relative;
  display: flex;
  flex-direction: column;
  padding: 0;
  overflow: hidden;
  background: radial-gradient(circle at center, rgba(20, 44, 52, 0.35), rgba(10, 14, 21, 0.96) 72%);
}

.echarts-canvas {
  flex: 1;
  min-height: 500px;
  width: 100%;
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
  .graph-workspace {
    grid-template-columns: 1fr;
  }
}
</style>
