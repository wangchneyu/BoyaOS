<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useMessage } from 'naive-ui'
import {
  AlertTriangle,
  BookOpenCheck,
  CheckCircle2,
  Edit3,
  Eye,
  EyeOff,
  Plus,
  RotateCcw,
  Search,
  Sparkles,
  Trash2
} from 'lucide-vue-next'
import MarkdownView from '@/components/common/MarkdownView.vue'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import type { KnowledgeNode, MistakeReason, MistakeRecordView, MistakeStats, MistakeSubject } from '@/types'

const route = useRoute()
const message = useMessage()
const agentStore = useAgentStore()

const loading = ref(false)
const mistakes = ref<MistakeRecordView[]>([])
const stats = ref<MistakeStats | null>(null)
const graphNodes = ref<KnowledgeNode[]>([])

const subjectFilter = ref<'ALL' | MistakeSubject>(
  ((route.query.subject as string) || 'ALL').toUpperCase() as 'ALL' | MistakeSubject
)
const reasonFilter = ref<'ALL' | MistakeReason>('ALL')
const dueOnly = ref(false)
const keyword = ref('')
const revealedSolutions = ref<Record<number, boolean>>({})

const showModal = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)

const form = ref<{
  subject: MistakeSubject
  knowledgeNodeId: number | null
  title: string
  questionText: string
  mistakeReason: MistakeReason
  solutionNote: string
  sourceBook: string
  dueImmediately: boolean
}>({
  subject: 'MATH',
  knowledgeNodeId: null,
  title: '',
  questionText: '',
  mistakeReason: 'METHOD_STUCK',
  solutionNote: '',
  sourceBook: '',
  dueImmediately: true
})

const subjectMeta: Record<MistakeSubject, { label: string; color: string }> = {
  MATH: { label: '数学一', color: '#2dd4bf' },
  CS408: { label: '408 专业课', color: '#38bdf8' },
  ENGLISH: { label: '英语一', color: '#f59e0b' },
  POLITICS: { label: '政治', color: '#a78bfa' }
}

const reasonMeta: Record<MistakeReason, { label: string; tagType: 'warning' | 'error' | 'info' | 'default' }> = {
  CONCEPT_GAP: { label: '概念模糊', tagType: 'warning' },
  METHOD_STUCK: { label: '思路卡壳', tagType: 'info' },
  CALC_ERROR: { label: '计算失误', tagType: 'error' },
  TRAP: { label: '审题陷阱', tagType: 'default' }
}

const masteryLabels: Record<number, { label: string; type: 'error' | 'warning' | 'success' }> = {
  0: { label: '待重刷', type: 'error' },
  1: { label: '一刷订正', type: 'warning' },
  2: { label: '已拿下', type: 'success' }
}

const nodeOptions = computed(() =>
  graphNodes.value.map((n) => ({
    label: `[${n.subject}] ${n.title}`,
    value: n.id
  }))
)

async function loadAll() {
  loading.value = true
  try {
    const [list, st] = await Promise.all([
      api.listMistakes({
        subject: subjectFilter.value,
        reason: reasonFilter.value,
        dueOnly: dueOnly.value,
        q: keyword.value.trim() || undefined
      }),
      api.getMistakeStats()
    ])
    mistakes.value = list
    stats.value = st
    agentStore.setPageFocus(
      subjectFilter.value === 'CS408' ? 'CS408' : 'GENERAL',
      { stats: st, count: list.length },
      `错题攻坚本：待重刷 ${st.dueTotal} 道`
    )
  } finally {
    loading.value = false
  }
}

async function ensureNodes() {
  if (graphNodes.value.length === 0) {
    const g = await api.getGraph()
    graphNodes.value = g.nodes
  }
}

function openCreateModal() {
  void ensureNodes()
  editingId.value = null
  form.value = {
    subject: subjectFilter.value === 'ALL' ? 'MATH' : subjectFilter.value,
    knowledgeNodeId: null,
    title: '',
    questionText: '',
    mistakeReason: 'METHOD_STUCK',
    solutionNote: '',
    sourceBook: '',
    dueImmediately: true
  }
  showModal.value = true
}

function openEditModal(item: MistakeRecordView) {
  void ensureNodes()
  editingId.value = item.id
  form.value = {
    subject: item.subject,
    knowledgeNodeId: item.knowledgeNodeId ?? null,
    title: item.title,
    questionText: item.questionText,
    mistakeReason: item.mistakeReason,
    solutionNote: item.solutionNote,
    sourceBook: item.sourceBook,
    dueImmediately: item.dueNow
  }
  showModal.value = true
}

async function submitForm() {
  if (!form.value.title.trim()) {
    message.warning('请填写错题标题或考点简述')
    return
  }
  saving.value = true
  try {
    if (editingId.value) {
      await api.updateMistake(editingId.value, {
        subject: form.value.subject,
        knowledgeNodeId: form.value.subject === 'CS408' ? form.value.knowledgeNodeId ?? 0 : 0,
        title: form.value.title.trim(),
        questionText: form.value.questionText.trim(),
        mistakeReason: form.value.mistakeReason,
        solutionNote: form.value.solutionNote.trim(),
        sourceBook: form.value.sourceBook.trim()
      })
      message.success('错题记录已更新')
    } else {
      await api.createMistake({
        subject: form.value.subject,
        knowledgeNodeId: form.value.subject === 'CS408' ? form.value.knowledgeNodeId : null,
        title: form.value.title.trim(),
        questionText: form.value.questionText.trim(),
        mistakeReason: form.value.mistakeReason,
        solutionNote: form.value.solutionNote.trim(),
        sourceBook: form.value.sourceBook.trim(),
        dueImmediately: form.value.dueImmediately
      })
      message.success('错题已入库，将按遗忘周期安排重刷')
    }
    showModal.value = false
    await loadAll()
  } catch (e) {
    message.error('保存失败：' + (e as Error).message)
  } finally {
    saving.value = false
  }
}

async function review(item: MistakeRecordView, passed: boolean) {
  const updated = await api.reviewMistake(item.id, passed)
  message.success(
    passed
      ? updated.masteryLevel >= 2
        ? `「${updated.title}」已彻底拿下（21天后抽检）`
        : `「${updated.title}」进入一刷订正（3天后重刷巩固）`
      : `「${updated.title}」已打回待重刷队列`
  )
  await loadAll()
}

async function removeMistake(item: MistakeRecordView) {
  await api.deleteMistake(item.id)
  message.info('已删除该错题')
  await loadAll()
}

function askAgent(item: MistakeRecordView) {
  agentStore.openWithFocus(
    item.subject === 'CS408' ? 'CS408' : 'GENERAL',
    {
      mistakeTitle: item.title,
      subject: item.subject,
      reason: reasonMeta[item.mistakeReason]?.label,
      questionText: item.questionText,
      solutionNote: item.solutionNote,
      node: item.knowledgeNodeTitle
    },
    `错题精析：${item.title}`
  )
}

function toggleReveal(id: number) {
  revealedSolutions.value[id] = !revealedSolutions.value[id]
}

watch([subjectFilter, reasonFilter, dueOnly], () => {
  void loadAll()
})

onMounted(() => {
  void Promise.all([loadAll(), ensureNodes()])
})
</script>

<template>
  <div class="mistakes-page">
    <!-- 顶部概览与筛选栏 -->
    <header class="boya-card m-toolbar">
      <div class="tb-top">
        <div class="tb-title">
          <AlertTriangle :size="18" color="#f59e0b" />
          <span>全科错题攻坚本</span>
          <span v-if="stats" class="boya-mono stat-badge">
            待重刷 {{ stats.dueTotal }} · 已拿下 {{ stats.masteredTotal }}/{{ stats.total }}
          </span>
        </div>

        <div class="tb-actions">
          <n-input
            v-model:value="keyword"
            size="small"
            clearable
            placeholder="搜索错题标题 / 考点 / 来源..."
            style="width: 220px"
            @keydown.enter="loadAll"
            @clear="loadAll"
          >
            <template #prefix><Search :size="13" /></template>
          </n-input>
          <n-checkbox v-model:checked="dueOnly">只看今日待重刷</n-checkbox>
          <n-button size="small" type="primary" @click="openCreateModal">
            <template #icon><Plus :size="14" /></template>
            随手记错题
          </n-button>
        </div>
      </div>

      <div class="tb-filters">
        <div class="pill-group">
          <button class="f-pill" :class="{ active: subjectFilter === 'ALL' }" @click="subjectFilter = 'ALL'">
            全部科目
          </button>
          <button
            v-for="(meta, code) in subjectMeta"
            :key="code"
            class="f-pill"
            :class="{ active: subjectFilter === code }"
            @click="subjectFilter = code as MistakeSubject"
          >
            <i class="dot" :style="{ background: meta.color }" />
            <span>{{ meta.label }}</span>
            <span v-if="stats" class="boya-mono sub-cnt">
              {{ stats.subjectDue[code] || 0 }}/{{ stats.subjectTotal[code] || 0 }}
            </span>
          </button>
        </div>

        <div class="pill-group">
          <button class="f-pill" :class="{ active: reasonFilter === 'ALL' }" @click="reasonFilter = 'ALL'">
            全部错因
          </button>
          <button
            v-for="(meta, rCode) in reasonMeta"
            :key="rCode"
            class="f-pill"
            :class="{ active: reasonFilter === rCode }"
            @click="reasonFilter = rCode as MistakeReason"
          >
            {{ meta.label }}
          </button>
        </div>
      </div>
    </header>

    <!-- 错题列表 -->
    <n-spin :show="loading">
      <div v-if="mistakes.length === 0" class="boya-card empty-box">
        <BookOpenCheck :size="36" color="#2dd4bf" />
        <h3>{{ dueOnly ? '今日待重刷错题已清空！' : '暂无匹配的错题记录' }}</h3>
        <p>把数学一卡壳的解题步骤、408 高频陷阱题随手记下来，比盲目刷十道简单题更提分。</p>
        <n-button type="primary" @click="openCreateModal">
          <template #icon><Plus :size="14" /></template>
          录入第一道错题
        </n-button>
      </div>

      <div v-else class="mistake-grid">
        <article
          v-for="item in mistakes"
          :key="item.id"
          class="boya-card mistake-card"
          :class="{ due: item.dueNow }"
        >
          <div class="mc-head">
            <div class="mc-tags">
              <span class="subj-pill" :style="{ borderColor: subjectMeta[item.subject]?.color, color: subjectMeta[item.subject]?.color }">
                {{ subjectMeta[item.subject]?.label }}
              </span>
              <n-tag size="tiny" :type="reasonMeta[item.mistakeReason]?.tagType" :bordered="false">
                {{ reasonMeta[item.mistakeReason]?.label }}
              </n-tag>
              <n-tag size="tiny" :type="masteryLabels[item.masteryLevel]?.type">
                {{ masteryLabels[item.masteryLevel]?.label }}
              </n-tag>
              <n-tag v-if="item.knowledgeNodeTitle" size="tiny" type="info" :bordered="false">
                关联：{{ item.knowledgeNodeTitle }}
              </n-tag>
            </div>
            <span v-if="item.sourceBook" class="boya-mono src-label">{{ item.sourceBook }}</span>
          </div>

          <h3 class="mc-title">{{ item.title }}</h3>
          <div v-if="item.questionText" class="mc-question">
            <MarkdownView :content="item.questionText" />
          </div>

          <!-- 正解与通法折叠区（防直接偷看答案） -->
          <div class="solution-box">
            <div class="sol-toggle">
              <n-button size="tiny" quaternary @click="toggleReveal(item.id)">
                <template #icon>
                  <EyeOff v-if="revealedSolutions[item.id]" :size="13" />
                  <Eye v-else :size="13" />
                </template>
                {{ revealedSolutions[item.id] ? '收起正解通法' : '先闭卷回忆思路，点此查看正解通法' }}
              </n-button>
              <span class="boya-mono review-meta">已重刷 {{ item.reviewCount }} 次</span>
            </div>
            <div v-if="revealedSolutions[item.id]" class="sol-content">
              <MarkdownView :content="item.solutionNote" empty-text="（暂未填写正解通法，可点右下角编辑补充）" />
            </div>
          </div>

          <div class="mc-footer">
            <div class="mc-review-btns">
              <n-button size="small" type="primary" secondary @click="review(item, true)">
                <template #icon><CheckCircle2 :size="14" /></template>
                重做对了
              </n-button>
              <n-button size="small" type="error" quaternary @click="review(item, false)">
                <template #icon><RotateCcw :size="13" /></template>
                又卡壳
              </n-button>
            </div>

            <div class="mc-ops">
              <n-button size="tiny" quaternary @click="askAgent(item)">
                <template #icon><Sparkles :size="13" /></template>
                问助教
              </n-button>
              <n-button size="tiny" quaternary @click="openEditModal(item)">
                <template #icon><Edit3 :size="13" /></template>
              </n-button>
              <n-button size="tiny" quaternary type="error" @click="removeMistake(item)">
                <template #icon><Trash2 :size="13" /></template>
              </n-button>
            </div>
          </div>
        </article>
      </div>
    </n-spin>

    <!-- 录入/编辑错题弹窗 -->
    <n-modal
      v-model:show="showModal"
      preset="card"
      :title="editingId ? '编辑错题复盘卡' : '录入数学一 / 408 错题'"
      style="width: 600px"
    >
      <div class="m-form">
        <div class="mf-row">
          <n-select
            v-model:value="form.subject"
            style="width: 140px"
            :options="[
              { label: '数学一', value: 'MATH' },
              { label: '408 专业课', value: 'CS408' },
              { label: '英语一', value: 'ENGLISH' },
              { label: '政治', value: 'POLITICS' }
            ]"
          />
          <n-select
            v-model:value="form.mistakeReason"
            style="width: 140px"
            :options="[
              { label: '思路卡壳', value: 'METHOD_STUCK' },
              { label: '概念模糊', value: 'CONCEPT_GAP' },
              { label: '计算失误', value: 'CALC_ERROR' },
              { label: '审题陷阱', value: 'TRAP' }
            ]"
          />
          <n-input v-model:value="form.sourceBook" placeholder="来源如：张宇1000题 / 2022-408" style="flex: 1" />
        </div>

        <n-select
          v-if="form.subject === 'CS408'"
          v-model:value="form.knowledgeNodeId"
          clearable
          filterable
          placeholder="可选：挂载到 408 知识图谱节点（如 虚拟内存与页式管理）"
          :options="nodeOptions"
        />

        <n-input v-model:value="form.title" placeholder="一句话概括考点或题眼，例如：中值定理构造辅助函数 / TLB 缺页串联计算" />

        <n-input
          v-model:value="form.questionText"
          type="textarea"
          :autosize="{ minRows: 2, maxRows: 5 }"
          placeholder="题干关键条件或当时卡壳的地方（支持纯文本或 LaTeX 写法如 \\int f(x)dx）"
        />

        <n-input
          v-model:value="form.solutionNote"
          type="textarea"
          :autosize="{ minRows: 3, maxRows: 7 }"
          placeholder="正解思路 / 秒杀通法 / 避坑警句"
        />

        <n-checkbox v-if="!editingId" v-model:checked="form.dueImmediately">
          立即加入「今日待重刷」列表（取消勾选则 12 小时后进入首轮重刷）
        </n-checkbox>
      </div>

      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showModal = false">取消</n-button>
          <n-button type="primary" :loading="saving" @click="submitForm">保存错题</n-button>
        </div>
      </template>
    </n-modal>
  </div>
</template>

<style scoped>
.mistakes-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.m-toolbar {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.tb-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.tb-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 600;
}

.stat-badge {
  font-size: 12px;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.1);
  padding: 2px 9px;
  border-radius: 999px;
}

.tb-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.tb-filters {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.pill-group {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.f-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.55);
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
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

.sub-cnt {
  font-size: 11px;
  opacity: 0.78;
}

.empty-box {
  text-align: center;
  padding: 48px 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  color: var(--text-secondary);
}

.mistake-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

@media (max-width: 960px) {
  .mistake-grid {
    grid-template-columns: 1fr;
  }
}

.mistake-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mistake-card.due {
  border-color: rgba(245, 158, 11, 0.35);
}

.mc-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.mc-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.subj-pill {
  font-size: 11px;
  padding: 1px 7px;
  border-radius: 4px;
  border: 1px solid;
  font-weight: 600;
}

.src-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.mc-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: #f8fafc;
}

.mc-question {
  margin: 0;
  font-size: 13px;
  color: #cbd5e1;
  line-height: 1.55;
  white-space: pre-wrap;
}

.solution-box {
  background: rgba(12, 17, 24, 0.72);
  border: 1px dashed var(--border-subtle);
  border-radius: 8px;
  padding: 8px 10px;
}

.sol-toggle {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.review-meta {
  font-size: 11px;
  color: var(--text-secondary);
}

.sol-content {
  margin-top: 6px;
  padding-top: 6px;
  border-top: 1px solid rgba(148, 163, 184, 0.14);
  font-size: 13px;
  color: #99f6e4;
  line-height: 1.6;
  white-space: pre-wrap;
}

.mc-footer {
  margin-top: auto;
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 4px;
}

.mc-review-btns,
.mc-ops {
  display: flex;
  gap: 6px;
  align-items: center;
}

.m-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mf-row {
  display: flex;
  gap: 8px;
  align-items: center;
}
</style>
