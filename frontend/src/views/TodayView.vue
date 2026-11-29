<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, CheckCircle2, Play, Sparkles, Timer } from 'lucide-vue-next'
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
  agentStore.setPageFocus('GENERAL', { todaySessions: sessions.length, vocabDueCount: vocabQ.cards.length }, '今日作战台全局战况')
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
    <!-- 第一行：13 个月全周期 GitHub 风格战力热力图（全宽铺满） -->
    <ContributionHeatmap ref="heatmapRef" />

    <!-- 第二行：今天干什么（左） + 怎么执行与习惯闭环（右），双卡等高齐平 -->
    <div class="action-grid">
      <!-- 左卡：考场生物钟同频课表 + 抗遗忘直达 -->
      <section class="boya-card col-card">
        <div class="card-head">
          <div class="title-group">
            <span class="card-title">今天干什么 · 考场节奏与待办</span>
            <n-tag v-if="phaseStore.isPreviewing" size="tiny" type="warning">阶段预览中</n-tag>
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
            <div class="sch-time boya-mono">{{ item.timeRange }}</div>
            <div class="sch-main">
              <div class="sch-title">{{ item.title }}</div>
              <div v-if="item.abMode" class="sch-note">AB 日 3h 整块轮换（单日 408 / 双日 英一）</div>
            </div>
            <n-tag v-if="isCurrentSlot(item.timeRange)" size="tiny" type="success">当前时段</n-tag>
          </div>
        </div>

        <div class="due-strip">
          <div class="due-pill" @click="router.push('/vocab')">
            <span class="due-pill-label">英一词根卡待刷</span>
            <span class="due-pill-right boya-mono">
              <b>{{ vocabDueCount }}</b>
              <ArrowRight :size="13" />
            </span>
          </div>
          <div class="due-pill" @click="router.push('/sentences')">
            <span class="due-pill-label">长难句剥洋葱待练</span>
            <span class="due-pill-right boya-mono">
              <b>{{ sentenceDueCount }}</b>
              <ArrowRight :size="13" />
            </span>
          </div>
        </div>
      </section>

      <!-- 右卡：一键进入禅专注 + 今日极简习惯闭环 -->
      <section class="boya-card col-card">
        <div class="card-head">
          <span class="card-title">怎么干 · 专注沉浸室与习惯闭环</span>
          <n-button size="tiny" quaternary @click="router.push('/focus')">
            <template #icon><Timer :size="13" /></template>
            打开专注室 →
          </n-button>
        </div>

        <!-- 极简禅专注快捷发射条 -->
        <div class="zen-launch-box">
          <div class="zl-top">
            <n-radio-group v-model:value="quickSubject" size="small">
              <n-radio-button v-for="s in quickSubjects" :key="s.value" :value="s.value">
                {{ s.label }}
              </n-radio-button>
            </n-radio-group>
            <n-button
              v-if="timerStore.mode === 'IDLE'"
              type="primary"
              size="small"
              @click="launchQuickZen"
            >
              <template #icon><Play :size="13" /></template>
              开 75m 禅专注
            </n-button>
            <n-button v-else type="success" size="small" @click="timerStore.zenActive = true">
              回到全屏禅境
            </n-button>
          </div>
          <div class="zl-foot">
            <CheckCircle2 :size="13" color="#2dd4bf" />
            <span>
              今日已结算 <b>{{ todaySessions.length }}</b> 块（自主输出
              <b>{{ todaySessions.filter((s) => s.qualityMode === 'DEEP_OUTPUT').length }}</b> 块）
            </span>
          </div>
        </div>

        <!-- 今日极简习惯勾选 -->
        <div class="habits-section" v-if="habitLog">
          <div class="habits-head">
            <span>今日习惯闭环</span>
            <span class="boya-mono sub-badge">
              背英语 {{ Math.round((habitLog.englishStudySeconds || 0) / 60) }}m · 神经重放 ×{{ habitLog.neuralReplayCount || 0 }}
            </span>
          </div>
          <div class="habit-list">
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
        </div>
      </section>
    </div>
  </div>
</template>

<style scoped>
.today-layout {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.action-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  align-items: stretch;
}

.col-card {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 14px;
  height: 100%;
}

.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.title-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
}

.sub-badge {
  font-size: 12px;
  color: #5eead4;
}

.schedule-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
}

.schedule-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 12px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.55);
  border: 1px solid var(--border-subtle);
}

.schedule-item.active {
  border-color: rgba(45, 212, 191, 0.5);
  background: rgba(45, 212, 191, 0.08);
}

.sch-time {
  font-size: 12px;
  color: #5eead4;
  min-width: 88px;
}

.sch-main {
  flex: 1;
}

.sch-title {
  font-size: 13px;
}

.sch-note {
  font-size: 11px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.due-strip {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
}

.due-pill {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 11px 13px;
  border-radius: 9px;
  background: rgba(45, 212, 191, 0.08);
  border: 1px solid rgba(45, 212, 191, 0.25);
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.due-pill:hover {
  border-color: rgba(45, 212, 191, 0.65);
  background: rgba(45, 212, 191, 0.14);
}

.due-pill-label {
  font-size: 12.5px;
  color: var(--text-primary);
}

.due-pill-right {
  display: flex;
  align-items: center;
  gap: 4px;
  color: #5eead4;
  font-size: 15px;
}

.zen-launch-box {
  padding: 12px 14px;
  border-radius: 10px;
  background: rgba(45, 212, 191, 0.06);
  border: 1px solid rgba(45, 212, 191, 0.25);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.zl-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.zl-foot {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
}

.zl-foot b {
  color: #5eead4;
}

.habits-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.habits-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  color: var(--text-secondary);
}

.habit-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.habit-row {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 7px 10px;
  border-radius: 7px;
  background: rgba(12, 17, 24, 0.45);
  cursor: pointer;
  font-size: 12.5px;
  transition: background 0.15s ease;
}

.habit-row:hover {
  background: rgba(148, 163, 184, 0.08);
}

.habit-row.done {
  color: var(--text-secondary);
  text-decoration: line-through;
}

@media (max-width: 1080px) {
  .action-grid {
    grid-template-columns: 1fr;
  }
}
</style>
