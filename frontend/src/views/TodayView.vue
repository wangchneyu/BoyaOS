<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, BookOpen, NotebookPen, Play, Sparkles, SplitSquareVertical, Timer } from 'lucide-vue-next'
import ContributionHeatmap from '@/components/heatmap/ContributionHeatmap.vue'
import { usePhaseStore } from '@/stores/phaseStore'
import { useTimerStore } from '@/stores/timerStore'
import { useAgentStore } from '@/stores/agentStore'
import { api } from '@/api'
import type { DailyHabitLog, FocusSessionLog, SubjectType } from '@/types'

const router = useRouter()
const phaseStore = usePhaseStore()
const agentStore = useAgentStore()
const timerStore = useTimerStore()

const heatmapRef = ref<InstanceType<typeof ContributionHeatmap> | null>(null)
const habitLog = ref<DailyHabitLog | null>(null)
const todaySessions = ref<FocusSessionLog[]>([])
const vocabDueCount = ref(0)
const sentenceDueCount = ref(0)
const quickSubject = ref<SubjectType>('MATH')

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

const quickSubjects: { label: string; value: SubjectType }[] = [
  { label: '数学一', value: 'MATH' },
  { label: '408', value: 'CS408' },
  { label: '英语一', value: 'ENGLISH' },
  { label: '预热', value: 'PREHEAT' },
  { label: '政治', value: 'POLITICS' }
]

async function loadTodayDashboard() {
  const [habit, sessions, vocabQ, sentQ] = await Promise.all([
    api.getTodayHabits(),
    api.listTodayFocus(),
    api.getDueQueue('EN_VOCAB'),
    api.getDueQueue('EN_SENTENCE')
  ])
  habitLog.value = habit
  todaySessions.value = sessions
  vocabDueCount.value = vocabQ.cards.length
  sentenceDueCount.value = sentQ.cards.length
  agentStore.setPageFocus(
    'GENERAL',
    { todaySessions: sessions.length, vocabDueCount: vocabQ.cards.length },
    '今日作战台全局战况'
  )
}

async function handleToggle(key: string) {
  habitLog.value = await api.toggleHabit(key)
  await heatmapRef.value?.loadHeatmap()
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

    <!-- 下半屏：撑满剩余视口高度，左右双列对称收口 -->
    <div class="action-grid">
      <!-- 左列：今日考场节奏 + 三大直达入口 -->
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
            <n-tag v-if="isCurrentSlot(item.timeRange)" size="tiny" type="success" :bordered="false">
              进行时段
            </n-tag>
          </div>
        </div>

        <div class="quick-nav-strip">
          <button class="quick-tile" @click="router.push('/vocab')">
            <div class="qt-top">
              <BookOpen :size="14" color="#5eead4" />
              <span>英一词根待刷</span>
            </div>
            <div class="qt-bottom boya-mono">
              <b>{{ vocabDueCount }}</b>
              <ArrowRight :size="14" />
            </div>
          </button>

          <button class="quick-tile" @click="router.push('/sentences')">
            <div class="qt-top">
              <SplitSquareVertical :size="14" color="#5eead4" />
              <span>长难句剥洋葱</span>
            </div>
            <div class="qt-bottom boya-mono">
              <b>{{ sentenceDueCount }}</b>
              <ArrowRight :size="14" />
            </div>
          </button>

          <button class="quick-tile" @click="router.push('/journal')">
            <div class="qt-top">
              <NotebookPen :size="14" color="#5eead4" />
              <span>今日放空随笔</span>
            </div>
            <div class="qt-bottom">
              <span class="qt-action">写一笔</span>
              <ArrowRight :size="14" />
            </div>
          </button>
        </div>
      </section>

      <!-- 右列：今日战绩概览 + 一键禅专注 + 习惯闭环 -->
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

        <!-- 5 项习惯闭环，均匀铺满剩余空间 -->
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
  gap: 14px;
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

/* 左列：三段考场课表自然撑满 */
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
  padding: 14px 16px;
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
  min-width: 96px;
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

/* 左列底部：三大直达卡片 */
.quick-nav-strip {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  flex-shrink: 0;
}

.quick-tile {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 10px;
  padding: 12px 14px;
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
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
}

.qt-bottom {
  display: flex;
  justify-content: space-between;
  align-items: center;
  color: #5eead4;
}

.qt-bottom b {
  font-size: 20px;
  font-weight: 700;
  color: #f8fafc;
}

.qt-action {
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
}

/* 右列顶部：4 格紧凑指标 */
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
  padding: 10px 12px;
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

/* 右列中段：一体化禅专注发射条 */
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

/* 右列底段：5 条习惯均匀撑满 */
.habit-list {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.habit-row {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 13px;
  min-height: 38px;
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
}
</style>
