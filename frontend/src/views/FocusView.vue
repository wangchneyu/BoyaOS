<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useMessage } from 'naive-ui'
import { CheckCircle2, Flame, Maximize2, Play, PlusCircle, ShieldAlert } from 'lucide-vue-next'
import { useTimerStore } from '@/stores/timerStore'
import { usePhaseStore } from '@/stores/phaseStore'
import { api } from '@/api'
import type { FocusSessionLog, QualityMode, SubjectType } from '@/types'

const message = useMessage()
const timerStore = useTimerStore()
const phaseStore = usePhaseStore()

const selectedSubject = ref<SubjectType>('MATH')
const presetMinutes = ref<number>(75)
const goalInput = ref('')
const todaySessions = ref<FocusSessionLog[]>([])
const showBackfillModal = ref(false)

const backfillForm = ref<{
  subject: SubjectType
  durationMinutes: number
  qualityMode: QualityMode
  restCompleted: boolean
}>({
  subject: 'MATH',
  durationMinutes: 75,
  qualityMode: 'DEEP_OUTPUT',
  restCompleted: true
})

const subjects: { label: string; tag: string; value: SubjectType }[] = [
  { label: '数学一', tag: '上午主战', value: 'MATH' },
  { label: '408 专业课', tag: '下午核心', value: 'CS408' },
  { label: '英语一', tag: '阅读/长难句', value: 'ENGLISH' },
  { label: '专业预热', tag: 'Hot100/期末', value: 'PREHEAT' },
  { label: '政治', tag: '晚间收尾', value: 'POLITICS' }
]

const presets = [
  { label: '75 + 15', desc: '科学标准 Ultradian', focus: 75, rest: 15 },
  { label: '50 + 10', desc: '晚间轻记忆块', focus: 50, rest: 10 },
  { label: '180m', desc: '考场整卷模考', focus: 180, rest: 15 }
]

const previewClock = computed(() => `${String(presetMinutes.value).padStart(2, '0')}:00`)

async function loadSessions() {
  todaySessions.value = await api.listTodayFocus()
}

async function startZenFocus() {
  const breakMin = presetMinutes.value === 50 ? 10 : phaseStore.displayPhase?.breakMinutes || 15
  await timerStore.startFocus(selectedSubject.value, presetMinutes.value, breakMin, goalInput.value)
}

async function handleZombieResolve(z: FocusSessionLog, action: 'DEEP_OUTPUT' | 'PASSIVE_WATCH' | 'ABANDON') {
  if (action === 'ABANDON') {
    await api.abandonFocus(z.id)
  } else {
    await api.completeFocus(z.id, action, false, z.durationMinutes)
  }
  timerStore.zombieSessions = timerStore.zombieSessions.filter((item) => item.id !== z.id)
  await loadSessions()
}

async function submitBackfill() {
  await api.backfillFocus(backfillForm.value)
  showBackfillModal.value = false
  message.success('已补录今日专注块')
  await loadSessions()
}

onMounted(loadSessions)
</script>

<template>
  <div class="focus-room">
    <!-- 若已有进行中专注块，提供一键重返禅境 -->
    <div v-if="timerStore.mode !== 'IDLE'" class="boya-card resume-banner">
      <div>
        <div style="font-weight: 600; color: #5eead4">
          当前正在进行：{{ timerStore.mode === 'REST' ? '15 分钟离线恢复' : timerStore.subject }}
        </div>
        <div style="font-size: 12px; color: var(--text-secondary)">
          剩余 {{ Math.floor(timerStore.remainingSeconds / 60) }} 分 {{ timerStore.remainingSeconds % 60 }} 秒
        </div>
      </div>
      <n-button type="primary" @click="timerStore.zenActive = true">
        <template #icon><Maximize2 :size="15" /></template>
        重返全屏禅境
      </n-button>
    </div>

    <!-- 僵尸专注块自愈 -->
    <n-alert v-for="z in timerStore.zombieSessions" :key="z.id" type="warning" size="small">
      <template #icon><ShieldAlert :size="16" /></template>
      发现未结算的专注块（{{ z.subject }} · 开始于 {{ z.startedAt.slice(11, 16) }}）：
      <div style="margin-top: 6px; display: flex; gap: 6px">
        <n-button size="tiny" type="primary" @click="handleZombieResolve(z, 'DEEP_OUTPUT')">按自主输出结算</n-button>
        <n-button size="tiny" @click="handleZombieResolve(z, 'PASSIVE_WATCH')">按听课结算</n-button>
        <n-button size="tiny" type="error" quaternary @click="handleZombieResolve(z, 'ABANDON')">作废</n-button>
      </div>
    </n-alert>

    <!-- 主沉浸启动台 -->
    <section class="boya-card focus-launcher">
      <div class="launcher-top">
        <div class="launcher-title">
          <Flame :size="18" color="#2dd4bf" />
          <span>Ultradian 专注沉浸室</span>
        </div>
        <n-button size="small" quaternary @click="showBackfillModal = true">
          <template #icon><PlusCircle :size="14" /></template>
          当日心流补录
        </n-button>
      </div>

      <div class="big-preview boya-mono">{{ previewClock }}</div>

      <div class="subject-pills">
        <button
          v-for="s in subjects"
          :key="s.value"
          class="subj-pill"
          :class="{ active: selectedSubject === s.value }"
          @click="selectedSubject = s.value"
        >
          <b>{{ s.label }}</b>
          <span>{{ s.tag }}</span>
        </button>
      </div>

      <div class="preset-row">
        <button
          v-for="p in presets"
          :key="p.focus"
          class="preset-card"
          :class="{ active: presetMinutes === p.focus }"
          @click="presetMinutes = p.focus"
        >
          <div class="boya-mono preset-num">{{ p.label }}</div>
          <div class="preset-desc">{{ p.desc }}</div>
        </button>
      </div>

      <div class="goal-wrap">
        <n-input
          v-model:value="goalInput"
          placeholder="（可选）写一句本次 75 分钟唯一要啃下的目标，比如：搞定张宇第 4 讲中值定理 12 道例题"
          size="large"
          @keydown.enter="startZenFocus"
        />
      </div>

      <n-button type="primary" size="large" round class="launch-btn" @click="startZenFocus">
        <template #icon><Play :size="17" /></template>
        进入全屏禅模式开始专注
      </n-button>
    </section>

    <!-- 今日已完成记录 -->
    <section class="boya-card today-log-card">
      <div class="log-head">
        <span>今日已结算专注块（{{ todaySessions.length }}）</span>
        <span class="boya-mono" style="font-size: 12px; color: #5eead4">
          高质量自主输出 {{ todaySessions.filter((s) => s.qualityMode === 'DEEP_OUTPUT').length }} 块
        </span>
      </div>
      <div v-if="todaySessions.length === 0" class="empty-log">
        今天还没有结算记录，选好学科点击上方按钮进入全屏禅境吧。
      </div>
      <div v-else class="log-list">
        <div v-for="s in todaySessions" :key="s.id" class="log-item">
          <CheckCircle2 :size="14" :color="s.qualityMode === 'DEEP_OUTPUT' ? '#2dd4bf' : '#94a3b8'" />
          <span class="boya-mono">{{ s.subject }}</span>
          <span>{{ s.durationMinutes }}m</span>
          <n-tag size="tiny" :type="s.qualityMode === 'DEEP_OUTPUT' ? 'success' : 'default'" :bordered="false">
            {{ s.qualityMode === 'DEEP_OUTPUT' ? '自主输出' : '纯听课' }}
          </n-tag>
          <n-tag v-if="s.isBackfill" size="tiny" :bordered="false">补录</n-tag>
          <span class="log-time boya-mono">{{ (s.completedAt || '').slice(11, 16) }}</span>
        </div>
      </div>
    </section>

    <!-- 当日补录弹窗 -->
    <n-modal v-model:show="showBackfillModal" preset="card" title="当日心流专注补录（仅限今日）" style="width: 420px">
      <n-form label-placement="left" label-width="86">
        <n-form-item label="学科">
          <n-select v-model:value="backfillForm.subject" :options="subjects.map((s) => ({ label: s.label, value: s.value }))" />
        </n-form-item>
        <n-form-item label="时长(分钟)">
          <n-input-number v-model:value="backfillForm.durationMinutes" :min="15" :max="240" style="width: 100%" />
        </n-form-item>
        <n-form-item label="真实质量">
          <n-radio-group v-model:value="backfillForm.qualityMode">
            <n-radio value="DEEP_OUTPUT">自主做题/闭卷</n-radio>
            <n-radio value="PASSIVE_WATCH">纯听课/游离</n-radio>
          </n-radio-group>
        </n-form-item>
        <n-form-item label="完成休息">
          <n-switch v-model:value="backfillForm.restCompleted" />
        </n-form-item>
      </n-form>
      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showBackfillModal = false">取消</n-button>
          <n-button type="primary" @click="submitBackfill">确认补录</n-button>
        </div>
      </template>
    </n-modal>
  </div>
</template>

<style scoped>
.focus-room {
  max-width: 860px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.resume-banner {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-color: rgba(45, 212, 191, 0.45);
  background: rgba(45, 212, 191, 0.08);
}

.focus-launcher {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 20px;
  padding: 26px 30px 32px;
  background: radial-gradient(circle at top, rgba(45, 212, 191, 0.08), transparent 55%), var(--bg-surface);
}

.launcher-top {
  width: 100%;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.launcher-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 600;
}

.big-preview {
  font-size: 72px;
  font-weight: 700;
  letter-spacing: 3px;
  line-height: 1;
  color: #f8fafc;
}

.subject-pills {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  justify-content: center;
}

.subj-pill {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 8px 16px;
  border-radius: 10px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.6);
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.15s ease;
}

.subj-pill b {
  font-size: 13px;
  color: var(--text-primary);
}

.subj-pill span {
  font-size: 11px;
  margin-top: 2px;
}

.subj-pill.active {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.14);
}

.preset-row {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  width: 100%;
  max-width: 560px;
}

.preset-card {
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.55);
  color: var(--text-secondary);
  cursor: pointer;
  text-align: center;
  transition: all 0.15s ease;
}

.preset-card.active {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.12);
  color: #5eead4;
}

.preset-num {
  font-size: 15px;
  font-weight: 700;
  color: #f8fafc;
}

.preset-desc {
  font-size: 11px;
  margin-top: 3px;
}

.goal-wrap {
  width: 100%;
  max-width: 560px;
}

.launch-btn {
  padding: 0 36px;
  height: 44px;
  font-size: 15px;
  font-weight: 600;
  box-shadow: 0 0 24px rgba(45, 212, 191, 0.25);
}

.log-head {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 10px;
}

.empty-log {
  font-size: 12px;
  color: var(--text-secondary);
  padding: 8px 0;
}

.log-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.log-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  background: rgba(12, 17, 24, 0.5);
  font-size: 12.5px;
}

.log-time {
  margin-left: auto;
  color: var(--text-secondary);
  font-size: 11px;
}
</style>
