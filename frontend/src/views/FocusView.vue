<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useMessage } from 'naive-ui'
import { CheckCircle2, Flame, History, Maximize2, Play, PlusCircle, ShieldAlert } from 'lucide-vue-next'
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
const showLogModal = ref(false)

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
  { label: '75 + 15', desc: '科学标准 · 匹配 3 小时真考场', focus: 75, rest: 15 },
  { label: '50 + 10', desc: '晚间轻记忆 · 词根与复盘', focus: 50, rest: 10 },
  { label: '180m', desc: '全真模考 · 整卷连续输出', focus: 180, rest: 15 }
]

const activePreset = computed(() => presets.find((p) => p.focus === presetMinutes.value) || presets[0])
const previewClock = computed(() => `${String(presetMinutes.value).padStart(2, '0')}:00`)
const deepCount = computed(() => todaySessions.value.filter((s) => s.qualityMode === 'DEEP_OUTPUT').length)

const mockPacingMap: Record<string, string> = {
  MATH: '选填 70m → 解答大题 95m → 核验收尾 15m',
  CS408: '40道选择 60m → 4道大题 105m → 检查涂卡 15m',
  ENGLISH: '完形+新题型 30m → 4篇阅读 70m → 翻译 25m → 大小作文 55m',
  POLITICS: '选择题 40m → 分析题 125m → 检查 15m',
  PREHEAT: '上半场 85m → 核心攻坚 80m → 检查收尾 15m'
}
const mockPacingSummary = computed(() => mockPacingMap[selectedSubject.value] || mockPacingMap.PREHEAT)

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
  <div class="focus-stage">
    <!-- 柔和呼吸极光背景层 -->
    <div class="stage-aura aura-teal" />
    <div class="stage-aura aura-indigo" />

    <!-- 顶栏：极简克制，不抢视觉焦点 -->
    <header class="stage-header">
      <div class="stage-brand">
        <Flame :size="16" color="#2dd4bf" />
        <span>Ultradian 专注沉浸室</span>
      </div>

      <div class="stage-actions">
        <button
          v-if="timerStore.mode !== 'IDLE'"
          class="ghost-pill resume-pill"
          @click="timerStore.zenActive = true"
        >
          <Maximize2 :size="13" />
          <span>重返进行中禅境（{{ Math.floor(timerStore.remainingSeconds / 60) }}:{{ String(timerStore.remainingSeconds % 60).padStart(2, '0') }}）</span>
        </button>

        <button class="ghost-pill" @click="showLogModal = true">
          <History :size="13" />
          <span>今日已结算 {{ todaySessions.length }} 块</span>
          <span v-if="deepCount > 0" class="pill-accent">· 自主 {{ deepCount }}</span>
        </button>

        <button class="ghost-pill" @click="showBackfillModal = true">
          <PlusCircle :size="13" />
          <span>心流补录</span>
        </button>
      </div>
    </header>

    <!-- 僵尸专注块自愈（仅异常中断时出现） -->
    <div v-if="timerStore.zombieSessions.length > 0" class="zombie-wrap">
      <n-alert v-for="z in timerStore.zombieSessions" :key="z.id" type="warning" size="small">
        <template #icon><ShieldAlert :size="15" /></template>
        未结算专注块（{{ z.subject }} · 开始于 {{ z.startedAt.slice(11, 16) }}）：
        <span style="display: inline-flex; gap: 6px; margin-left: 8px">
          <n-button size="tiny" type="primary" @click="handleZombieResolve(z, 'DEEP_OUTPUT')">自主输出</n-button>
          <n-button size="tiny" @click="handleZombieResolve(z, 'PASSIVE_WATCH')">听课</n-button>
          <n-button size="tiny" type="error" quaternary @click="handleZombieResolve(z, 'ABANDON')">作废</n-button>
        </span>
      </n-alert>
    </div>

    <!-- 中央沉浸主舞台 -->
    <main class="stage-center">
      <!-- 节律切换胶囊 -->
      <div class="preset-segment">
        <button
          v-for="p in presets"
          :key="p.focus"
          class="seg-btn boya-mono"
          :class="{ active: presetMinutes === p.focus }"
          @click="presetMinutes = p.focus"
        >
          {{ p.label }}
        </button>
      </div>

      <!-- 巨型时钟 + 极细呼吸光环 -->
      <div class="clock-halo">
        <div class="big-preview boya-mono">{{ previewClock }}</div>
        <div class="clock-caption">{{ activePreset.desc }}</div>
      </div>

      <!-- 学科轻胶囊 -->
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

      <div v-if="presetMinutes === 180" class="mock-pacing-strip boya-mono">
        <span class="mp-tag">180m 考场配速</span>
        <span>{{ mockPacingSummary }}</span>
      </div>

      <!-- 极简底线意图输入 -->
      <div class="goal-wrap">
        <input
          v-model="goalInput"
          class="zen-goal-input"
          placeholder="（可选）写一句本轮唯一要啃下的目标，按 Enter 直接进入全屏禅境..."
          @keydown.enter="startZenFocus"
        />
      </div>

      <!-- 启动主按钮 -->
      <button class="launch-btn" @click="startZenFocus">
        <Play :size="17" fill="currentColor" />
        <span>进入全屏禅模式开始专注</span>
      </button>
    </main>

    <!-- 底部留白微提示 -->
    <footer class="stage-footer">
      进入后将锁定为全屏极简禅境 · 仅保留全屏、结束与放弃，杜绝中途分心
    </footer>

    <!-- 今日记录弹窗（保持主画面绝对单一纯粹） -->
    <n-modal v-model:show="showLogModal" preset="card" :title="`今日已结算专注块（${todaySessions.length}）`" style="width: 460px">
      <div v-if="todaySessions.length === 0" class="empty-log">
        今天还没有结算记录，选好学科开启第一个专注块吧。
      </div>
      <div v-else class="log-list">
        <div v-for="s in todaySessions" :key="s.id" class="log-item">
          <CheckCircle2 :size="14" :color="s.qualityMode === 'DEEP_OUTPUT' ? '#2dd4bf' : '#94a3b8'" />
          <span class="boya-mono" style="font-weight: 600">{{ s.subject }}</span>
          <span class="boya-mono">{{ s.durationMinutes }}m</span>
          <n-tag size="tiny" :type="s.qualityMode === 'DEEP_OUTPUT' ? 'success' : 'default'" :bordered="false">
            {{ s.qualityMode === 'DEEP_OUTPUT' ? '自主输出' : '纯听课' }}
          </n-tag>
          <n-tag v-if="s.isBackfill" size="tiny" :bordered="false">补录</n-tag>
          <span class="log-time boya-mono">{{ (s.completedAt || '').slice(11, 16) }}</span>
        </div>
      </div>
    </n-modal>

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
.focus-stage {
  position: relative;
  min-height: calc(100vh - 96px);
  width: 100%;
  border-radius: 18px;
  border: 1px solid rgba(148, 163, 184, 0.12);
  background: radial-gradient(ellipse at 50% 24%, rgba(20, 48, 56, 0.65), rgba(10, 14, 21, 0.96) 72%);
  overflow: hidden;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 22px 28px 20px;
}

.stage-aura {
  position: absolute;
  border-radius: 50%;
  filter: blur(95px);
  pointer-events: none;
  z-index: 0;
  animation: stageBreath 11s ease-in-out infinite alternate;
}

.aura-teal {
  width: 520px;
  height: 360px;
  top: -80px;
  left: 50%;
  transform: translateX(-50%);
  background: rgba(45, 212, 191, 0.12);
}

.aura-indigo {
  width: 460px;
  height: 320px;
  bottom: -120px;
  right: 12%;
  background: rgba(56, 189, 248, 0.07);
  animation-delay: -5s;
}

@keyframes stageBreath {
  0% {
    opacity: 0.55;
    transform: translateX(-50%) scale(0.96);
  }
  100% {
    opacity: 0.95;
    transform: translateX(-50%) scale(1.06);
  }
}

.stage-header,
.zombie-wrap,
.stage-center,
.stage-footer {
  position: relative;
  z-index: 1;
}

.stage-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.stage-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: rgba(226, 232, 240, 0.85);
  letter-spacing: 0.4px;
}

.stage-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.ghost-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border-radius: 999px;
  border: 1px solid rgba(148, 163, 184, 0.16);
  background: rgba(15, 23, 34, 0.45);
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.18s ease;
}

.ghost-pill:hover {
  border-color: rgba(45, 212, 191, 0.45);
  color: #e2e8f0;
  background: rgba(45, 212, 191, 0.08);
}

.pill-accent {
  color: #5eead4;
}

.resume-pill {
  border-color: rgba(45, 212, 191, 0.5);
  background: rgba(45, 212, 191, 0.14);
  color: #5eead4;
}

.zombie-wrap {
  max-width: 680px;
  width: 100%;
  margin: 12px auto 0;
}

.stage-center {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 24px;
  padding: 20px 0;
}

.preset-segment {
  display: inline-flex;
  padding: 4px;
  border-radius: 999px;
  background: rgba(10, 14, 21, 0.65);
  border: 1px solid rgba(148, 163, 184, 0.14);
  gap: 4px;
}

.seg-btn {
  padding: 7px 20px;
  border-radius: 999px;
  border: none;
  background: transparent;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  transition: all 0.18s ease;
}

.seg-btn:hover {
  color: #f1f5f9;
}

.seg-btn.active {
  background: rgba(45, 212, 191, 0.18);
  color: #5eead4;
  box-shadow: inset 0 0 0 1px rgba(45, 212, 191, 0.45);
}

.clock-halo {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 16px 40px;
  border-radius: 28px;
  background: radial-gradient(circle, rgba(45, 212, 191, 0.06), transparent 70%);
}

.big-preview {
  font-size: clamp(76px, 9.5vw, 112px);
  font-weight: 700;
  letter-spacing: 5px;
  line-height: 1;
  color: #f8fafc;
  text-shadow: 0 0 42px rgba(45, 212, 191, 0.16);
}

.clock-caption {
  font-size: 13px;
  color: rgba(148, 163, 184, 0.85);
  letter-spacing: 0.6px;
}

.subject-pills {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
}

.subj-pill {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-width: 102px;
  padding: 10px 16px;
  border-radius: 12px;
  border: 1px solid rgba(148, 163, 184, 0.14);
  background: rgba(12, 17, 25, 0.52);
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.18s ease;
}

.subj-pill:hover {
  border-color: rgba(148, 163, 184, 0.34);
  transform: translateY(-1px);
}

.subj-pill b {
  font-size: 13px;
  color: #e2e8f0;
}

.subj-pill span {
  font-size: 11px;
  margin-top: 2px;
  opacity: 0.78;
}

.subj-pill.active {
  border-color: rgba(45, 212, 191, 0.7);
  background: rgba(45, 212, 191, 0.14);
  box-shadow: 0 0 20px rgba(45, 212, 191, 0.12);
}

.subj-pill.active b {
  color: #5eead4;
}

.goal-wrap {
  width: 100%;
  max-width: 600px;
}

.zen-goal-input {
  width: 100%;
  background: rgba(10, 14, 21, 0.42);
  border: none;
  border-bottom: 1px solid rgba(148, 163, 184, 0.24);
  border-radius: 10px 10px 0 0;
  padding: 12px 16px;
  color: #f1f5f9;
  font-size: 14px;
  text-align: center;
  outline: none;
  transition: all 0.2s ease;
}

.zen-goal-input::placeholder {
  color: rgba(148, 163, 184, 0.55);
}

.zen-goal-input:focus {
  border-bottom-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.06);
}

.launch-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  height: 48px;
  padding: 0 40px;
  border-radius: 999px;
  border: none;
  background: linear-gradient(135deg, #2dd4bf, #14b8a6);
  color: #06201d;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.4px;
  cursor: pointer;
  box-shadow: 0 8px 32px rgba(45, 212, 191, 0.32);
  transition: all 0.2s ease;
}

.launch-btn:hover {
  transform: translateY(-2px);
  box-shadow: 0 12px 38px rgba(45, 212, 191, 0.46);
  filter: brightness(1.06);
}

.launch-btn:active {
  transform: translateY(0);
}

.stage-footer {
  text-align: center;
  font-size: 12px;
  color: rgba(148, 163, 184, 0.5);
  letter-spacing: 0.3px;
}

.empty-log {
  font-size: 13px;
  color: var(--text-secondary);
  padding: 12px 0;
  text-align: center;
}

.log-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 360px;
  overflow-y: auto;
}

.log-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.65);
  border: 1px solid var(--border-subtle);
  font-size: 13px;
}

.log-time {
  margin-left: auto;
  color: var(--text-secondary);
  font-size: 11px;
}

.mock-pacing-strip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  border-radius: 999px;
  background: rgba(45, 212, 191, 0.08);
  border: 1px solid rgba(45, 212, 191, 0.25);
  color: #cbd5e1;
  font-size: 12px;
}

.mp-tag {
  color: #5eead4;
  font-weight: 600;
}
</style>
