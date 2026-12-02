<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import { Check, CloudRain, Coffee, Maximize, Minimize, Square, VolumeX, Waves } from 'lucide-vue-next'
import { useTimerStore } from '@/stores/timerStore'
import { useAmbientSound, type AmbientKind } from '@/composables/useAmbientSound'
import { playGentleChime } from '@/composables/useChime'
import { api } from '@/api'
import type { QualityMode } from '@/types'

const message = useMessage()
const timerStore = useTimerStore()
const ambient = useAmbientSound()

const isFullscreen = ref(false)
const sessionTakeaway = ref('')
const bjClock = ref('')

function getStudyToday(): string {
  const now = new Date(Date.now() - 4 * 3600 * 1000)
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(now)
}
let bjTimer: number | null = null

const bjFmt = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  hour12: false,
  hour: '2-digit',
  minute: '2-digit'
})

const subjectLabels: Record<string, string> = {
  MATH: '数学一 · 深度推演',
  CS408: '408 专业课',
  ENGLISH: '英语一',
  PREHEAT: '专业预热 / 编程',
  POLITICS: '政治'
}

const clockDisplay = computed(() => {
  const sec = timerStore.remainingSeconds
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

// SVG 圆环周长 (r=154)
const RADIUS = 154
const CIRCUMFERENCE = 2 * Math.PI * RADIUS
const strokeDashoffset = computed(() => {
  const pct = timerStore.progressPercent / 100
  return CIRCUMFERENCE * (1 - pct)
})

const examSegmentsMap: Record<string, { label: string; minutes: number }[]> = {
  CS408: [
    { label: '40 道客观选择题', minutes: 60 },
    { label: '4 道综合应用大题', minutes: 105 },
    { label: '核验错漏与收尾', minutes: 15 }
  ],
  MATH: [
    { label: '选择 + 填空题', minutes: 70 },
    { label: '解答大题攻坚', minutes: 95 },
    { label: '验算易错点', minutes: 15 }
  ],
  ENGLISH: [
    { label: '完形 + 新题型', minutes: 30 },
    { label: '4 篇精细阅读', minutes: 70 },
    { label: '英译汉翻译', minutes: 25 },
    { label: '大小作文输出', minutes: 55 }
  ]
}

const activeMockMilestone = computed(() => {
  if (timerStore.mode !== 'FOCUS' || timerStore.durationMinutes < 170) return null
  const elapsedMin = Math.max(0, Math.floor(timerStore.elapsedSeconds / 60))
  const segs = examSegmentsMap[timerStore.subject] || [
    { label: '前半程推进', minutes: 85 },
    { label: '核心难点攻坚', minutes: 80 },
    { label: '检查收尾', minutes: 15 }
  ]
  let acc = 0
  for (let i = 0; i < segs.length; i++) {
    acc += segs[i].minutes
    if (elapsedMin < acc || i === segs.length - 1) {
      return {
        step: `${i + 1}/${segs.length}`,
        label: segs[i].label,
        elapsedMin,
        sectionRemainMin: Math.max(0, acc - elapsedMin)
      }
    }
  }
  return null
})

watch(
  () => timerStore.isFinished,
  (done) => {
    if (done) {
      playGentleChime()
      if (timerStore.mode === 'FOCUS') {
        timerStore.openQualitySettlement()
      }
    }
  }
)

watch(
  () => timerStore.mode,
  (m) => {
    if (m === 'IDLE') {
      ambient.stop()
      if (document.fullscreenElement) {
        void document.exitFullscreen()
      }
    }
  }
)

function onFullscreenChange() {
  isFullscreen.value = Boolean(document.fullscreenElement)
}

function toggleFullscreen() {
  if (!document.fullscreenElement) {
    void document.documentElement.requestFullscreen()
  } else {
    void document.exitFullscreen()
  }
}

function cycleAmbient(next: AmbientKind) {
  ambient.start(ambient.kind.value === next ? 'OFF' : next)
}

async function handleSettle(quality: QualityMode, enterRest: boolean) {
  const subj = subjectLabels[timerStore.subject] || timerStore.subject
  const takeaway = sessionTakeaway.value.trim()
  await timerStore.settleQuality(quality, enterRest)
  if (takeaway) {
    const todayStr = getStudyToday()
    try {
      const jv = await api.getJournal(todayStr)
      const prev = jv.entry?.content || ''
      const stamp = new Date().toTimeString().slice(0, 5)
      const snippet = `【${stamp} ${subj}收获】\n${takeaway}`
      const nextContent = prev.trim() ? `${prev.trim()}\n\n${snippet}` : snippet
      await api.saveJournal(todayStr, {
        title: jv.entry?.title || '',
        content: nextContent,
        moodScore: jv.entry?.moodScore ?? null,
        energyScore: jv.entry?.energyScore ?? null
      })
      sessionTakeaway.value = ''
      message.success('专注已结算，收获已同步至今日「放空随笔」！')
    } catch {
      message.success(quality === 'DEEP_OUTPUT' ? '高质量自主输出已计入战力热力图！' : '已诚实记录本次专注')
    }
  } else {
    message.success(quality === 'DEEP_OUTPUT' ? '高质量自主输出已计入战力热力图！' : '已诚实记录本次专注')
  }
  if (!enterRest) {
    ambient.stop()
  }
}

async function handleAbandon() {
  ambient.stop()
  await timerStore.abandonCurrent()
  message.info('已放弃本次专注块')
}

onMounted(() => {
  bjClock.value = bjFmt.format(new Date())
  bjTimer = window.setInterval(() => {
    bjClock.value = bjFmt.format(new Date())
  }, 1000)
  document.addEventListener('fullscreenchange', onFullscreenChange)
})

onUnmounted(() => {
  if (bjTimer !== null) clearInterval(bjTimer)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  ambient.stop()
})
</script>

<template>
  <transition name="zen-fade">
    <div
      v-if="timerStore.zenActive && timerStore.mode !== 'IDLE'"
      class="zen-backdrop"
      :class="{ 'is-rest': timerStore.mode === 'REST' }"
    >
      <!-- 呼吸极光氛围背景 -->
      <div class="aurora-orb orb-1" />
      <div class="aurora-orb orb-2" />

      <!-- 顶部极简栏 -->
      <header class="zen-top">
        <div class="zen-brand">
          <span class="zen-dot" />
          <span>筑塔 · 沉浸禅境</span>
          <span class="zen-sep">·</span>
          <span class="boya-mono zen-bj">北京 {{ bjClock }}</span>
        </div>

        <div class="zen-top-actions">
          <button class="ghost-btn" @click="toggleFullscreen" title="切换全屏">
            <Minimize v-if="isFullscreen" :size="15" />
            <Maximize v-else :size="15" />
            <span>{{ isFullscreen ? '退出全屏' : '全屏' }}</span>
          </button>
        </div>
      </header>

      <!-- 中央巨幕专注圆环与倒计时 -->
      <main class="zen-center">
        <div class="subject-badge">
          <Coffee v-if="timerStore.mode === 'REST'" :size="14" />
          <span>
            {{
              timerStore.mode === 'REST'
                ? '15 分钟离线恢复 · 神经重放巩固中'
                : subjectLabels[timerStore.subject] || timerStore.subject
            }}
          </span>
        </div>

        <div v-if="timerStore.intention && timerStore.mode === 'FOCUS'" class="intention-line">
          “{{ timerStore.intention }}”
        </div>

        <div class="ring-stage">
          <svg class="progress-ring" viewBox="0 0 340 340">
            <circle class="ring-track" cx="170" cy="170" :r="RADIUS" />
            <circle
              class="ring-fill"
              cx="170"
              cy="170"
              :r="RADIUS"
              :stroke-dasharray="CIRCUMFERENCE"
              :stroke-dashoffset="strokeDashoffset"
            />
          </svg>
          <div class="ring-content">
            <div class="giant-clock boya-mono">{{ clockDisplay }}</div>
            <div class="ring-sub">
              {{
                timerStore.mode === 'REST'
                  ? '放下笔 · 远眺 · 严禁刷手机'
                  : `已完成 ${timerStore.progressPercent}% · 保持心流`
              }}
            </div>
          </div>
        </div>

        <div v-if="activeMockMilestone" class="mock-milestone-pill boya-mono">
          <span>模考第 {{ activeMockMilestone.step }} 段 · {{ activeMockMilestone.label }}</span>
          <span style="color: #5eead4">本段余 {{ activeMockMilestone.sectionRemainMin }}m</span>
        </div>

        <!-- 底部柔和控制坞 -->
        <div class="zen-dock">
          <div class="ambient-group">
            <button
              class="dock-pill"
              :class="{ active: ambient.kind.value === 'RAIN' }"
              @click="cycleAmbient('RAIN')"
            >
              <CloudRain :size="14" />
              <span>细雨白噪</span>
            </button>
            <button
              class="dock-pill"
              :class="{ active: ambient.kind.value === 'BROWN' }"
              @click="cycleAmbient('BROWN')"
            >
              <Waves :size="14" />
              <span>深沉褐噪</span>
            </button>
            <button v-if="ambient.kind.value !== 'OFF'" class="dock-pill" @click="ambient.stop()">
              <VolumeX :size="14" />
              <span>静音</span>
            </button>
          </div>

          <div class="action-group" v-if="timerStore.mode === 'FOCUS'">
            <n-button type="primary" round @click="timerStore.openQualitySettlement()">
              <template #icon><Check :size="15" /></template>
              结束
            </n-button>
            <n-button quaternary round type="error" @click="handleAbandon">
              <template #icon><Square :size="13" /></template>
              放弃
            </n-button>
          </div>

          <div class="action-group" v-else>
            <n-button type="warning" secondary round @click="timerStore.finishRest()">
              完成恢复，退出禅境
            </n-button>
          </div>
        </div>
      </main>
    </div>
  </transition>

  <!-- 3 秒反伪勤奋质量核验弹窗 -->
  <n-modal
    :show="Boolean(timerStore.pendingQualitySession)"
    preset="card"
    title="3 秒真实质检 · 杜绝伪勤奋"
    style="width: 480px; max-width: 92vw"
    :closable="false"
  >
    <p style="margin: 0 0 14px; color: var(--text-secondary); font-size: 13px">
      刚才这一段（约 {{ timerStore.pendingQualitySession?.durationMinutes }} 分钟），你真实的投入状态是？
    </p>
    <div class="quality-list">
      <button class="quality-option primary" @click="handleSettle('DEEP_OUTPUT', true)">
        <div class="q-title">高强度自主做题 / 闭卷推演</div>
        <div class="q-desc">入驻高阶热力图 + 进入 15 分钟离线恢复</div>
      </button>
      <button class="quality-option secondary" @click="handleSettle('DEEP_OUTPUT', false)">
        <div class="q-title">高强度自主做题 / 闭卷推演（直接结算）</div>
        <div class="q-desc">计入高阶热力图，暂不进入休息倒计时</div>
      </button>
      <button class="quality-option passive" @click="handleSettle('PASSIVE_WATCH', true)">
        <div class="q-title">纯听网课 / 状态游离</div>
        <div class="q-desc">诚实降级，当日热力图封顶 Lv.2</div>
      </button>
    </div>
    <div class="takeaway-box">
      <n-input
        v-model:value="sessionTakeaway"
        size="small"
        placeholder="顺手记 1 句本块最通透/卡壳的地方（可选，自动追加进今日放空随笔）"
      />
    </div>
    <div v-if="!timerStore.isFinished" class="quality-footer">
      <n-button size="small" quaternary @click="timerStore.pendingQualitySession = null">
        误触？返回继续专注
      </n-button>
    </div>
  </n-modal>
</template>

<style scoped>
.zen-backdrop {
  position: fixed;
  inset: 0;
  z-index: 1500;
  background: #070b11;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  overflow: hidden;
  --zen-accent: #2dd4bf;
  --zen-glow: rgba(45, 212, 191, 0.22);
}

.zen-backdrop.is-rest {
  --zen-accent: #f59e0b;
  --zen-glow: rgba(245, 158, 11, 0.2);
}

.aurora-orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(120px);
  pointer-events: none;
  animation: breathe 10s ease-in-out infinite;
}

.orb-1 {
  width: 540px;
  height: 540px;
  top: -120px;
  left: -80px;
  background: var(--zen-glow);
}

.orb-2 {
  width: 480px;
  height: 480px;
  bottom: -140px;
  right: -60px;
  background: rgba(56, 189, 248, 0.14);
  animation-delay: -5s;
}

@keyframes breathe {
  0%, 100% { transform: scale(1); opacity: 0.72; }
  50% { transform: scale(1.12); opacity: 1; }
}

.zen-top {
  position: relative;
  z-index: 2;
  padding: 20px 30px;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.zen-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--text-secondary);
}

.zen-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--zen-accent);
  box-shadow: 0 0 10px var(--zen-accent);
}

.zen-sep {
  opacity: 0.4;
}

.zen-bj {
  color: #e2e8f0;
}

.zen-top-actions {
  display: flex;
  gap: 8px;
}

.ghost-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border-radius: 999px;
  border: 1px solid rgba(148, 163, 184, 0.2);
  background: rgba(15, 23, 34, 0.55);
  color: #cbd5e1;
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.ghost-btn:hover {
  border-color: var(--zen-accent);
  color: #f8fafc;
}

.zen-center {
  position: relative;
  z-index: 2;
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 20px;
  padding-bottom: 36px;
}

.subject-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 16px;
  border-radius: 999px;
  background: rgba(19, 26, 36, 0.75);
  border: 1px solid rgba(148, 163, 184, 0.2);
  color: var(--zen-accent);
  font-size: 13px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.intention-line {
  font-size: 16px;
  color: #cbd5e1;
  letter-spacing: 0.3px;
}

.ring-stage {
  position: relative;
  width: 340px;
  height: 340px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.progress-ring {
  position: absolute;
  inset: 0;
  transform: rotate(-90deg);
}

.ring-track {
  fill: none;
  stroke: rgba(148, 163, 184, 0.12);
  stroke-width: 6;
}

.ring-fill {
  fill: none;
  stroke: var(--zen-accent);
  stroke-width: 6;
  stroke-linecap: round;
  transition: stroke-dashoffset 0.5s linear;
  filter: drop-shadow(0 0 8px var(--zen-glow));
}

.ring-content {
  text-align: center;
}

.giant-clock {
  font-size: 76px;
  font-weight: 700;
  letter-spacing: 3px;
  line-height: 1;
  color: #f8fafc;
  font-variant-numeric: tabular-nums;
}

.ring-sub {
  margin-top: 12px;
  font-size: 13px;
  color: var(--text-secondary);
}

.zen-dock {
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
}

.ambient-group,
.action-group {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  justify-content: center;
}

.dock-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: 999px;
  border: 1px solid rgba(148, 163, 184, 0.18);
  background: rgba(15, 23, 34, 0.6);
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.dock-pill:hover {
  color: #f8fafc;
}

.dock-pill.active {
  border-color: var(--zen-accent);
  color: var(--zen-accent);
  background: rgba(45, 212, 191, 0.12);
}

.zen-fade-enter-active,
.zen-fade-leave-active {
  transition: opacity 0.25s ease;
}
.zen-fade-enter-from,
.zen-fade-leave-to {
  opacity: 0;
}

.quality-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.quality-option {
  width: 100%;
  text-align: left;
  padding: 12px 16px;
  border-radius: 10px;
  cursor: pointer;
  transition: all 0.16s ease;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.quality-option.primary {
  border: 1px solid rgba(45, 212, 191, 0.7);
  background: linear-gradient(135deg, rgba(45, 212, 191, 0.22), rgba(20, 184, 166, 0.14));
  color: #f0fdfa;
}

.quality-option.primary:hover {
  background: linear-gradient(135deg, rgba(45, 212, 191, 0.32), rgba(20, 184, 166, 0.22));
}

.quality-option.secondary {
  border: 1px solid rgba(45, 212, 191, 0.3);
  background: rgba(45, 212, 191, 0.08);
  color: #e2e8f0;
}

.quality-option.secondary:hover {
  border-color: rgba(45, 212, 191, 0.55);
  background: rgba(45, 212, 191, 0.14);
}

.quality-option.passive {
  border: 1px dashed rgba(148, 163, 184, 0.32);
  background: rgba(15, 23, 34, 0.5);
  color: #cbd5e1;
}

.quality-option.passive:hover {
  border-color: rgba(148, 163, 184, 0.6);
  background: rgba(30, 41, 59, 0.6);
}

.takeaway-box {
  margin-top: 12px;
}

.q-title {
  font-size: 14px;
  font-weight: 600;
  line-height: 1.4;
}

.q-desc {
  font-size: 12px;
  opacity: 0.78;
  line-height: 1.4;
}

.quality-footer {
  margin-top: 12px;
  display: flex;
  justify-content: flex-end;
}

.mock-milestone-pill {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  padding: 6px 14px;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.72);
  border: 1px solid rgba(45, 212, 191, 0.28);
  color: #e2e8f0;
  font-size: 12px;
}
</style>
