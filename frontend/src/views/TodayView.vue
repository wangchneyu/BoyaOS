<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useMessage } from 'naive-ui'
import {
  ArrowRight,
  BookOpen,
  CloudSun,
  Moon,
  Network,
  NotebookPen,
  Play,
  Shield,
  Sparkles,
  SplitSquareVertical,
  Timer
} from 'lucide-vue-next'
import ContributionHeatmap from '@/components/heatmap/ContributionHeatmap.vue'
import { usePhaseStore } from '@/stores/phaseStore'
import { useTimerStore } from '@/stores/timerStore'
import { useAgentStore } from '@/stores/agentStore'
import { api } from '@/api'
import type { CompanionBriefing, DailyHabitLog, FocusSessionLog, RecommendedNode, SubjectType, WellnessPayload } from '@/types'

const router = useRouter()
const message = useMessage()
const phaseStore = usePhaseStore()
const agentStore = useAgentStore()
const timerStore = useTimerStore()

const heatmapRef = ref<InstanceType<typeof ContributionHeatmap> | null>(null)
const habitLog = ref<DailyHabitLog | null>(null)
const todaySessions = ref<FocusSessionLog[]>([])
const vocabDueCount = ref(0)
const sentenceDueCount = ref(0)
const graphCompletedCount = ref(0)
const graphTotalCount = ref(28)
const quickSubject = ref<SubjectType>('MATH')

const todayWellness = ref<WellnessPayload>({})
const briefing = ref<CompanionBriefing | null>(null)
const next408Nodes = ref<RecommendedNode[]>([])
const togglingBuffer = ref(false)

const isBufferMode = computed(() => Boolean(phaseStore.current?.settings?.bufferMode))

const radarSummaryText = computed(() => {
  if (!briefing.value) return '保持稳态节奏，先做完今天最核心的自主输出块。'
  const w = briefing.value.weather
  const weatherPart =
    w && w.online
      ? `${w.city} ${w.condition}${w.currentTemp !== null && w.currentTemp !== undefined ? ' ' + w.currentTemp + '℃' : ''} · ${w.clothingTip}`
      : ''
  const line = briefing.value.lines?.[0] || ''
  return [weatherPart, line].filter(Boolean).join(' ｜ ') || '今日状态雷达已就绪'
})

function getStudyToday(): string {
  const now = new Date(Date.now() - 4 * 3600 * 1000)
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(now)
}
const todayStr = getStudyToday()

const activeSchedule = computed(() => phaseStore.displayPhase?.scheduleTemplate || [])
const deepOutputCount = computed(
  () => todaySessions.value.filter((s) => s.qualityMode === 'DEEP_OUTPUT').length
)
const englishMinutes = computed(() => Math.round((habitLog.value?.englishStudySeconds || 0) / 60))
const habitProgress = computed(() => {
  const list = habitLog.value?.checklistJson || []
  const done = list.filter((i) => i.done).length
  return `${done}/${list.length}`
})

const wellnessSummaryText = computed(() => {
  const s = todayWellness.value.sleep
  const d = todayWellness.value.diet
  const sleepPart = typeof s?.durationHours === 'number' ? `昨晚睡眠 ${s.durationHours}h` : '睡眠尚未记录'
  const lunchMap: Record<string, string> = {
    BALANCED: '午餐稳态均衡',
    HIGH_CARB: '午餐高碳水注意防困',
    LIGHT: '午餐轻食'
  }
  const lunchPart = d?.lunch ? lunchMap[d.lunch] || '饮食已记' : '饮食待记录'
  return `${sleepPart} · ${lunchPart}`
})

const quickSubjects: { label: string; value: SubjectType }[] = [
  { label: '数学一', value: 'MATH' },
  { label: '408', value: 'CS408' },
  { label: '英语一', value: 'ENGLISH' },
  { label: '预热', value: 'PREHEAT' },
  { label: '政治', value: 'POLITICS' }
]

async function loadTodayDashboard() {
  const [habit, sessions, vocabQ, sentQ, graphView, journalView, brief, recNodes] = await Promise.all([
    api.getTodayHabits(),
    api.listTodayFocus(),
    api.getDueQueue('EN_VOCAB'),
    api.getDueQueue('EN_SENTENCE'),
    api.getGraph(),
    api.getJournal(todayStr),
    api.getBriefing().catch(() => null),
    api.getGraphRecommendations(3).catch(() => [])
  ])
  habitLog.value = habit
  todaySessions.value = sessions
  vocabDueCount.value = vocabQ.cards.length
  sentenceDueCount.value = sentQ.cards.length
  graphTotalCount.value = graphView.nodes.length
  graphCompletedCount.value = graphView.nodes.filter((n) => n.masteryStatus === 'COMPLETED').length
  todayWellness.value = (journalView.entry?.dietPayload || {}) as WellnessPayload
  briefing.value = brief
  next408Nodes.value = recNodes

  agentStore.setPageFocus(
    'GENERAL',
    { todaySessions: sessions.length, vocabDueCount: vocabQ.cards.length },
    '今日作战台全局战况'
  )
}

async function toggleBufferMode() {
  togglingBuffer.value = true
  try {
    const next = !isBufferMode.value
    await api.updateSettings({ bufferMode: next })
    await phaseStore.refresh()
    const vocabQ = await api.getDueQueue('EN_VOCAB')
    vocabDueCount.value = vocabQ.cards.length
    message.success(next ? '已开启低谷保底模式：仅推高危到期卡，守住不断链即可！' : '已切回常规全量复习模式')
  } finally {
    togglingBuffer.value = false
  }
}

async function handleToggle(key: string) {
  habitLog.value = await api.toggleHabit(key)
  await heatmapRef.value?.loadHeatmap()
}

function resolveScheduleSubject(raw: string): SubjectType {
  const s = (raw || '').toUpperCase()
  if (s.includes('MATH')) return 'MATH'
  if (s.includes('CS408')) return 'CS408'
  if (s.includes('ENGLISH')) return 'ENGLISH'
  if (s.includes('POLITICS')) return 'POLITICS'
  return 'PREHEAT'
}

async function launchSlotFocus(rawSubject: string) {
  const subj = resolveScheduleSubject(rawSubject)
  quickSubject.value = subj
  const focusMin = phaseStore.displayPhase?.focusMinutes || 75
  const breakMin = phaseStore.displayPhase?.breakMinutes || 15
  await timerStore.startFocus(subj, focusMin, breakMin)
  message.success(`已按计划启动 ${focusMin}m 禅专注`)
}

async function launchQuickZen() {
  const focusMin = phaseStore.displayPhase?.focusMinutes || 75
  const breakMin = phaseStore.displayPhase?.breakMinutes || 15
  await timerStore.startFocus(quickSubject.value, focusMin, breakMin)
}

function isCurrentSlot(range: string): boolean {
  const hour = new Date().getHours()
  if (range.startsWith('08:30')) return hour >= 8 && hour < 12
  if (range.startsWith('14:00')) return hour >= 13 && hour < 18
  if (range.startsWith('19:00')) return hour >= 18 && hour < 24
  return false
}

onMounted(loadTodayDashboard)
</script>

<template>
  <div class="today-layout">
    <!-- 上半屏：13 个月全周期战力热力图（全宽置顶） -->
    <ContributionHeatmap ref="heatmapRef" />

    <!-- 95分升华：Boya 晨间雷达与低谷保底防断链开关 -->
    <div class="boya-card radar-strip">
      <div class="radar-left">
        <CloudSun :size="16" color="#5eead4" style="flex-shrink: 0" />
        <span class="radar-text">{{ radarSummaryText }}</span>
        <n-tag v-if="briefing?.suggestBufferMode && !isBufferMode" size="tiny" type="warning" :bordered="false">
          建议开启低谷保底
        </n-tag>
      </div>
      <n-button
        size="tiny"
        :type="isBufferMode ? 'warning' : 'default'"
        :secondary="!isBufferMode"
        :loading="togglingBuffer"
        @click="toggleBufferMode"
      >
        <template #icon><Shield :size="13" /></template>
        低谷保底模式：{{ isBufferMode ? '已开启' : '关闭' }}
      </n-button>
    </div>

    <!-- 下半屏：撑满剩余视口高度，左右双列对称收口 -->
    <div class="action-grid">
      <!-- 左列：今日考场节奏 + 四大直达入口 -->
      <section class="boya-card col-card">
        <div class="card-head">
          <div class="title-group">
            <span class="card-title">今日作战计划</span>
            <span v-if="phaseStore.displayPhase" class="phase-chip">
              {{ phaseStore.displayPhase.phaseName }}
            </span>
          </div>
          <n-button
            size="tiny"
            secondary
            type="primary"
            @click="agentStore.openWithFocus('GENERAL', null, '诊断今日待办与节奏')"
          >
            <template #icon><Sparkles :size="12" /></template>
            问助教
          </n-button>
        </div>

        <div class="schedule-list">
          <div
            v-for="item in activeSchedule"
            :key="item.slot"
            class="schedule-item"
            :class="{ active: isCurrentSlot(item.timeRange) }"
          >
            <div class="sch-accent" />
            <div class="sch-time boya-mono">{{ item.timeRange }}</div>
            <div class="sch-main">
              <div class="sch-title">{{ item.title }}</div>
              <div v-if="item.abMode" class="sch-note">AB 日 3h 整块轮换（单日 408 / 双日 英一）</div>
            </div>
            <n-button size="tiny" quaternary type="primary" @click="launchSlotFocus(item.subject)">
              <template #icon><Play :size="11" /></template>
              开练
            </n-button>
          </div>
        </div>

        <div v-if="next408Nodes.length" class="next408-strip">
          <span class="n4-kicker">408 下一跳</span>
          <div class="n4-pills">
            <button
              v-for="item in next408Nodes"
              :key="item.id"
              type="button"
              class="n4-pill"
              :title="item.reason"
              @click="router.push({ path: '/graph', query: { node: String(item.id) } })"
            >
              <span class="n4-subj boya-mono">{{ item.subject }}</span>
              <span class="n4-title">{{ item.title }}</span>
              <span class="n4-reason">{{ item.reason }}</span>
            </button>
          </div>
        </div>

        <div class="quick-nav-strip">
          <button class="quick-tile" @click="router.push('/vocab')">
            <div class="qt-top">
              <BookOpen :size="14" color="#5eead4" />
              <span>英一词根</span>
            </div>
            <div class="qt-bottom boya-mono">
              <b>{{ vocabDueCount }}</b>
              <ArrowRight :size="13" />
            </div>
          </button>

          <button class="quick-tile" @click="router.push('/sentences')">
            <div class="qt-top">
              <SplitSquareVertical :size="14" color="#5eead4" />
              <span>长难句</span>
            </div>
            <div class="qt-bottom boya-mono">
              <b>{{ sentenceDueCount }}</b>
              <ArrowRight :size="13" />
            </div>
          </button>

          <button class="quick-tile" @click="router.push('/graph')">
            <div class="qt-top">
              <Network :size="14" color="#5eead4" />
              <span>408 图谱</span>
            </div>
            <div class="qt-bottom boya-mono">
              <b>{{ graphCompletedCount }}/{{ graphTotalCount }}</b>
              <ArrowRight :size="13" />
            </div>
          </button>

          <button class="quick-tile" @click="router.push('/journal')">
            <div class="qt-top">
              <NotebookPen :size="14" color="#5eead4" />
              <span>放空随笔</span>
            </div>
            <div class="qt-bottom">
              <span class="qt-action">写一笔</span>
              <ArrowRight :size="13" />
            </div>
          </button>
        </div>
      </section>

      <!-- 右列：今日战绩概览 + 一键禅专注 + 睡眠与饮食专页入口 + 习惯闭环 -->
      <section class="boya-card col-card">
        <div class="card-head">
          <span class="card-title">今日执行与闭环</span>
          <n-button size="tiny" quaternary @click="router.push('/focus')">
            <template #icon><Timer :size="13" /></template>
            进入专注室 →
          </n-button>
        </div>

        <!-- 4 格精简实时指标 -->
        <div class="kpi-strip">
          <div class="kpi-cell">
            <span class="kpi-label">自主输出</span>
            <b class="kpi-val boya-mono">{{ deepOutputCount }}<small>块</small></b>
          </div>
          <div class="kpi-cell">
            <span class="kpi-label">背英语</span>
            <b class="kpi-val boya-mono">{{ englishMinutes }}<small>m</small></b>
          </div>
          <div class="kpi-cell">
            <span class="kpi-label">神经重放</span>
            <b class="kpi-val boya-mono">×{{ habitLog?.neuralReplayCount || 0 }}</b>
          </div>
          <div class="kpi-cell">
            <span class="kpi-label">习惯闭环</span>
            <b class="kpi-val boya-mono">{{ habitProgress }}</b>
          </div>
        </div>

        <!-- 一键直达 75m 禅专注 -->
        <div class="zen-launch-bar">
          <div class="subject-seg">
            <button
              v-for="s in quickSubjects"
              :key="s.value"
              class="seg-item"
              :class="{ active: quickSubject === s.value }"
              @click="quickSubject = s.value"
            >
              {{ s.label }}
            </button>
          </div>
          <button class="quick-zen-btn" @click="launchQuickZen">
            <Play :size="13" fill="currentColor" />
            <span>开 75m 禅专注</span>
          </button>
        </div>

        <!-- 大气直观的「睡眠与饮食」专页直达条 -->
        <button class="wellness-banner" @click="router.push('/wellness')">
          <div class="wb-left">
            <Moon :size="16" color="#a78bfa" />
            <div>
              <div class="wb-title">今日睡眠与脑力饮食</div>
              <div class="wb-sub">{{ wellnessSummaryText }}</div>
            </div>
          </div>
          <span class="wb-cta">
            去记录
            <ArrowRight :size="13" />
          </span>
        </button>

        <!-- 低谷保底模式心理托底横幅 -->
        <div v-if="isBufferMode" class="buffer-floor-banner">
          🛡️ 已开启低谷保底：今天只需守住 <b>1 个自主输出块 + 高危 FSRS 清零</b>，就算稳稳不断链！
        </div>

        <!-- 5 项习惯闭环 -->
        <div class="habit-list" v-if="habitLog">
          <div
            v-for="item in habitLog.checklistJson"
            :key="item.key"
            class="habit-row"
            :class="{ done: item.done }"
            @click="handleToggle(item.key)"
          >
            <n-checkbox :checked="Boolean(item.done)" @click.stop @update:checked="() => handleToggle(item.key)" />
            <span>{{ item.label }}</span>
          </div>
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.today-layout {
  min-height: calc(100vh - 92px);
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.action-grid {
  flex: 1;
  display: grid;
  grid-template-columns: 1.12fr 1fr;
  gap: 16px;
  align-items: stretch;
}

.col-card {
  display: flex;
  flex-direction: column;
  gap: 13px;
  height: 100%;
  padding: 18px 20px;
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-shrink: 0;
}

.title-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
  color: #f1f5f9;
}

.phase-chip {
  font-size: 11px;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.1);
  border: 1px solid rgba(45, 212, 191, 0.25);
  padding: 2px 8px;
  border-radius: 999px;
}

.schedule-list {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.schedule-item {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 13px 14px;
  border-radius: 11px;
  background: rgba(12, 17, 24, 0.52);
  border: 1px solid var(--border-subtle);
  transition: border-color 0.15s ease, background 0.15s ease;
}

.schedule-item.active {
  border-color: rgba(45, 212, 191, 0.55);
  background: rgba(45, 212, 191, 0.08);
}

.sch-accent {
  width: 3px;
  height: 28px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.25);
  flex-shrink: 0;
}

.schedule-item.active .sch-accent {
  background: #2dd4bf;
  box-shadow: 0 0 10px rgba(45, 212, 191, 0.6);
}

.sch-time {
  font-size: 13px;
  font-weight: 600;
  color: #5eead4;
  min-width: 92px;
}

.sch-main {
  flex: 1;
}

.sch-title {
  font-size: 14px;
  color: #e2e8f0;
  line-height: 1.4;
}

.sch-note {
  font-size: 11.5px;
  color: var(--text-secondary);
  margin-top: 3px;
}

.quick-nav-strip {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 9px;
  flex-shrink: 0;
}

.quick-tile {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 8px;
  padding: 11px 12px;
  border-radius: 11px;
  background: rgba(12, 17, 24, 0.58);
  border: 1px solid rgba(45, 212, 191, 0.2);
  cursor: pointer;
  text-align: left;
  transition: all 0.16s ease;
}

.quick-tile:hover {
  border-color: rgba(45, 212, 191, 0.6);
  background: rgba(45, 212, 191, 0.1);
  transform: translateY(-1px);
}

.qt-top {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 11.5px;
  color: var(--text-secondary);
}

.qt-bottom {
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: #5eead4;
}

.qt-bottom b {
  font-size: 18px;
  font-weight: 700;
  color: #f8fafc;
}

.qt-action {
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
}

.kpi-strip {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  flex-shrink: 0;
}

.kpi-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 9px 11px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.52);
  border: 1px solid var(--border-subtle);
}

.kpi-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.kpi-val {
  font-size: 18px;
  font-weight: 700;
  color: #f8fafc;
  line-height: 1.1;
}

.kpi-val small {
  font-size: 11px;
  font-weight: 500;
  color: #5eead4;
  margin-left: 2px;
}

.zen-launch-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 11px;
  background: rgba(45, 212, 191, 0.06);
  border: 1px solid rgba(45, 212, 191, 0.25);
  flex-shrink: 0;
  flex-wrap: wrap;
}

.subject-seg {
  display: inline-flex;
  gap: 4px;
  flex-wrap: wrap;
}

.seg-item {
  padding: 5px 10px;
  border-radius: 7px;
  border: none;
  background: transparent;
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.14s ease;
}

.seg-item:hover {
  color: #f1f5f9;
}

.seg-item.active {
  background: rgba(45, 212, 191, 0.2);
  color: #5eead4;
  font-weight: 600;
}

.quick-zen-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: 8px;
  border: none;
  background: linear-gradient(135deg, #2dd4bf, #14b8a6);
  color: #06201d;
  font-size: 12.5px;
  font-weight: 700;
  cursor: pointer;
  transition: all 0.16s ease;
}

.quick-zen-btn:hover {
  filter: brightness(1.08);
  transform: translateY(-1px);
}

.wellness-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 11px 14px;
  border-radius: 10px;
  background: rgba(167, 139, 250, 0.07);
  border: 1px solid rgba(167, 139, 250, 0.26);
  cursor: pointer;
  text-align: left;
  transition: all 0.15s ease;
  flex-shrink: 0;
}

.wellness-banner:hover {
  border-color: rgba(167, 139, 250, 0.6);
  background: rgba(167, 139, 250, 0.12);
}

.wb-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.wb-title {
  font-size: 13px;
  font-weight: 600;
  color: #f1f5f9;
}

.wb-sub {
  font-size: 11.5px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.wb-cta {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 600;
  color: #c4b5fd;
  flex-shrink: 0;
}

.habit-list {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.habit-row {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 13px;
  min-height: 36px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.48);
  border: 1px solid transparent;
  cursor: pointer;
  font-size: 13px;
  color: #e2e8f0;
  transition: all 0.15s ease;
}

.habit-row:hover {
  background: rgba(148, 163, 184, 0.08);
  border-color: var(--border-subtle);
}

.habit-row.done {
  color: var(--text-secondary);
  text-decoration: line-through;
  opacity: 0.72;
}

@media (max-width: 1080px) {
  .action-grid {
    grid-template-columns: 1fr;
  }
  .quick-nav-strip {
    grid-template-columns: repeat(2, 1fr);
  }
}

.radar-strip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  flex-wrap: wrap;
}

.radar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  min-width: 240px;
}

.radar-text {
  font-size: 12.5px;
  color: #cbd5e1;
  line-height: 1.45;
}

.buffer-floor-banner {
  padding: 8px 12px;
  border-radius: 9px;
  background: rgba(245, 158, 11, 0.1);
  border: 1px solid rgba(245, 158, 11, 0.32);
  color: #fde68a;
  font-size: 12px;
  line-height: 1.45;
}

.next408-strip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.56);
  border: 1px solid rgba(45, 212, 191, 0.16);
}

.n4-kicker {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 600;
  color: #5eead4;
}

.n4-pills {
  flex: 1;
  min-width: 0;
  display: flex;
  gap: 6px;
  overflow-x: auto;
}

.n4-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 8px;
  border-radius: 7px;
  border: 1px solid rgba(148, 163, 184, 0.16);
  background: rgba(15, 23, 42, 0.7);
  color: #e2e8f0;
  font-size: 11.5px;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.15s ease;
}

.n4-pill:hover {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.12);
}

.n4-subj {
  font-size: 10px;
  color: #5eead4;
}

.n4-reason {
  font-size: 10.5px;
  color: var(--text-secondary);
}
</style>
