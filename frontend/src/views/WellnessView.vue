<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { NButton, NInputNumber, NSpin, NTag, NTimePicker, useMessage } from 'naive-ui'
import {
  Check,
  ChevronLeft,
  ChevronRight,
  Droplets,
  Footprints,
  Minus,
  Moon,
  Plus,
  RefreshCw,
  Sparkles,
  Upload,
  Utensils
} from 'lucide-vue-next'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import type { WeeklyWellnessView, WellnessPayload } from '@/types'

function formatLocalIso(date: Date): string {
  const y = date.getFullYear()
  const m = String(date.getMonth() + 1).padStart(2, '0')
  const d = String(date.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function todayIso(): string {
  return formatLocalIso(new Date())
}

function addDaysIso(iso: string, delta: number): string {
  const [y, m, d] = iso.split('-').map(Number)
  return formatLocalIso(new Date(y, m - 1, d + delta))
}

function nowTimeStr(): string {
  const now = new Date()
  return `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`
}

function parseHhMm(str?: string): number | null {
  if (!str) return null
  const m = /^(\d{1,2}):(\d{2})$/.exec(str.trim())
  if (!m) return null
  const hh = Number(m[1])
  const mm = Number(m[2])
  if (hh < 0 || hh > 23 || mm < 0 || mm > 59) return null
  return hh * 60 + mm
}

function computeHoursBetween(bedtime?: string, wakeTime?: string): number | null {
  const bedMins = parseHhMm(bedtime)
  const wakeMins = parseHhMm(wakeTime)
  if (bedMins === null || wakeMins === null) return null
  let diffMins = wakeMins - bedMins
  if (diffMins <= 0) diffMins += 24 * 60
  const hours = Math.round((diffMins / 60) * 10) / 10
  return Math.max(0.5, Math.min(16, hours))
}

const message = useMessage()
const agentStore = useAgentStore()

const selectedDate = ref(todayIso())
const loading = ref(false)
const autoSavedAt = ref('')
const importingHuawei = ref(false)
const weekly = ref<WeeklyWellnessView | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)
const chartEl = ref<HTMLElement | null>(null)
let chart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

function defaultForm(): WellnessPayload {
  return {
    sleep: {
      source: 'MANUAL_QUICK',
      durationHours: 7,
      sleepScore: null,
      nap: 'NONE',
      bedtime: '',
      wakeTime: ''
    },
    diet: {
      breakfast: 'ATE',
      lunch: 'BALANCED',
      dinner: 'NORMAL',
      caffeine: 'NONE',
      hydrated: true,
      veggiesFruit: true,
      walked: false
    }
  }
}

const form = ref<WellnessPayload>(defaultForm())

const dateDisplay = computed(() => {
  const [y, m, d] = selectedDate.value.split('-').map(Number)
  const dt = new Date(y, m - 1, d)
  const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return `${y}年${m}月${d}日 · ${weekdays[dt.getDay()]}`
})

const isToday = computed(() => selectedDate.value === todayIso())

const sleepHours = computed(() => form.value.sleep?.durationHours ?? null)

const sleepStatus = computed(() => {
  const h = sleepHours.value
  if (h === null || h === undefined) return { label: '待记录', tone: 'neutral' as const }
  if (h >= 7.5) return { label: '黄金恢复', tone: 'teal' as const }
  if (h >= 6.5) return { label: '稳态达标', tone: 'sky' as const }
  return { label: '睡眠偏短', tone: 'rose' as const }
})

const stabilityScore = computed(() => {
  let score = 72
  const h = sleepHours.value
  if (typeof h === 'number') {
    if (h >= 7.5) score += 12
    else if (h >= 6.5) score += 6
    else if (h < 6) score -= 12
    else score -= 4
  }
  const nap = form.value.sleep?.nap
  if (nap === 'SHORT_20') score += 5
  else if (nap === 'LONG_40') score -= 4

  const diet = form.value.diet
  if (diet?.breakfast === 'ATE') score += 3
  else if (diet?.breakfast === 'SKIPPED') score -= 5

  if (diet?.lunch === 'BALANCED') score += 8
  else if (diet?.lunch === 'HIGH_CARB') score -= 14
  else if (diet?.lunch === 'LIGHT') score += 3

  if (diet?.dinner === 'HEAVY_LATE') score -= 6
  if (diet?.caffeine === 'AFTER_14') score -= 9
  else if (diet?.caffeine === 'BEFORE_14') score += 2

  if (diet?.hydrated) score += 3
  if (diet?.veggiesFruit) score += 2
  if (diet?.walked) score += 3

  return Math.max(25, Math.min(100, score))
})

const stabilityBadge = computed(() => {
  const s = stabilityScore.value
  if (form.value.diet?.lunch === 'HIGH_CARB') {
    return { text: '高碳 · 14:00易困', color: 'warning' as const }
  }
  if (form.value.diet?.caffeine === 'AFTER_14') {
    return { text: '14点后咖啡', color: 'error' as const }
  }
  if (s >= 88) return { text: '全天稳态', color: 'success' as const }
  if (s >= 72) return { text: '稳态良好', color: 'info' as const }
  return { text: '恢复偏弱', color: 'warning' as const }
})

const energyAdvice = computed(() => {
  const h = sleepHours.value ?? 7
  const lunch = form.value.diet?.lunch
  const caffeine = form.value.diet?.caffeine
  const nap = form.value.sleep?.nap

  const morning =
    h >= 7
      ? '09:00-11:30 前额叶清明，优先安排 408 难题或数学真题套卷'
      : '昨晚偏短，上午先做轻量 FSRS 词句与错题回顾，勿死磕超难题'

  const afternoon =
    lunch === 'HIGH_CARB'
      ? nap === 'SHORT_20'
        ? '高碳午餐 + 20m 小睡已对冲，14:30 后适合切入英语阅读'
        : '14:00-15:30 血糖波动易犯困，建议小睡 20m 或先刷英语词汇/长难句'
      : '14:00-17:00 血糖稳态窗口，可连续推进英一阅读 + 408 专题训练'

  const evening =
    caffeine === 'AFTER_14'
      ? '14:00 后已摄入咖啡因，今晚 22:30 后远离屏幕蓝光以防浅睡'
      : '建议 23:30 前合眼入睡，锁定明日 7.5h 黄金海马体记忆巩固'

  return [
    { label: '上午黄金档', text: morning, tone: h >= 7 ? 'teal' : 'amber' },
    { label: '午后防困档', text: afternoon, tone: lunch === 'HIGH_CARB' && nap !== 'SHORT_20' ? 'amber' : 'teal' },
    { label: '晚间收尾档', text: evening, tone: caffeine === 'AFTER_14' ? 'rose' : 'sky' }
  ]
})

async function loadDayAndWeekly() {
  loading.value = true
  try {
    const [journalRes, weeklyRes] = await Promise.all([
      api.getJournal(selectedDate.value),
      api.getWeeklyWellness()
    ])
    const saved = journalRes?.entry?.dietPayload as WellnessPayload | undefined
    const def = defaultForm()
    form.value = {
      sleep: { ...def.sleep, ...(saved?.sleep || {}) },
      diet: { ...def.diet, ...(saved?.diet || {}) }
    }
    weekly.value = weeklyRes
    await nextTick()
    renderChart()
  } finally {
    loading.value = false
  }
}

async function persistWellness(silent = true) {
  await api.saveDailyWellness(selectedDate.value, form.value)
  autoSavedAt.value = nowTimeStr()
  weekly.value = await api.getWeeklyWellness()
  await nextTick()
  renderChart()
  if (!silent) message.success('今日睡眠与饮食记录已保存')
}

function shiftDate(deltaDays: number) {
  selectedDate.value = addDaysIso(selectedDate.value, deltaDays)
}

function stepSleepHours(delta: number) {
  const cur = typeof form.value.sleep?.durationHours === 'number' ? form.value.sleep.durationHours : 7
  const next = Math.max(3, Math.min(12, Math.round((cur + delta) * 2) / 2))
  if (!form.value.sleep) form.value.sleep = {}
  form.value.sleep.source = 'MANUAL_QUICK'
  form.value.sleep.durationHours = next
  void persistWellness(true)
}

function onBedWakeChange(field: 'bedtime' | 'wakeTime', val: string) {
  if (!form.value.sleep) form.value.sleep = {}
  form.value.sleep[field] = val
  form.value.sleep.source = 'MANUAL_QUICK'
  const computedHours = computeHoursBetween(form.value.sleep.bedtime, form.value.sleep.wakeTime)
  if (computedHours !== null) {
    form.value.sleep.durationHours = computedHours
  }
  void persistWellness(true)
}

function setNap(nap: 'NONE' | 'SHORT_20' | 'LONG_40') {
  if (!form.value.sleep) form.value.sleep = {}
  form.value.sleep.nap = nap
  void persistWellness(true)
}

function setDiet<K extends keyof NonNullable<WellnessPayload['diet']>>(
  key: K,
  value: NonNullable<WellnessPayload['diet']>[K]
) {
  if (!form.value.diet) form.value.diet = {}
  form.value.diet[key] = value
  void persistWellness(true)
}

function triggerFileUpload() {
  fileInputRef.value?.click()
}

async function handleFileChange(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  importingHuawei.value = true
  try {
    const res = await api.importHuaweiSleep(file)
    message.success(res.message || `已同步 ${res.importedDays} 天华为睡眠记录`)
    await loadDayAndWeekly()
  } catch (err: any) {
    message.error(err?.response?.data?.message || '解析华为健康导出文件失败，请确认传入官方 ZIP 或睡眠 JSON')
  } finally {
    importingHuawei.value = false
    input.value = ''
  }
}

function dayDotTone(d: WeeklyWellnessView['days'][number]) {
  if (d.sleepHours == null) return 'empty'
  if (d.sleepHours >= 7) return 'good'
  if (d.sleepHours >= 6) return 'warn'
  return 'low'
}

function renderChart() {
  if (!chartEl.value || !weekly.value) return
  if (!chart) {
    chart = echarts.init(chartEl.value)
  }
  const days = weekly.value.days
  chart.setOption({
    backgroundColor: 'transparent',
    tooltip: {
      trigger: 'axis',
      backgroundColor: '#0b1220',
      borderColor: 'rgba(148, 163, 184, 0.25)',
      textStyle: { color: '#e2e8f0', fontSize: 12 }
    },
    legend: {
      top: 0,
      textStyle: { color: '#94a3b8', fontSize: 11 },
      data: ['深度产出块', '睡眠时长(h)', '华为睡眠分']
    },
    grid: { top: 34, right: 42, bottom: 24, left: 36 },
    xAxis: {
      type: 'category',
      data: days.map((d) => d.date.slice(5)),
      axisLabel: { color: '#94a3b8', fontSize: 11 },
      axisLine: { lineStyle: { color: 'rgba(148,163,184,0.18)' } }
    },
    yAxis: [
      {
        type: 'value',
        name: '小时/块',
        min: 0,
        max: 11,
        nameTextStyle: { color: '#64748b', fontSize: 10 },
        axisLabel: { color: '#64748b', fontSize: 10 },
        splitLine: { lineStyle: { color: 'rgba(148,163,184,0.07)' } }
      },
      {
        type: 'value',
        name: '睡眠分',
        min: 0,
        max: 100,
        nameTextStyle: { color: '#64748b', fontSize: 10 },
        axisLabel: { color: '#64748b', fontSize: 10 },
        splitLine: { show: false }
      }
    ],
    series: [
      {
        name: '深度产出块',
        type: 'bar',
        barWidth: 16,
        itemStyle: {
          borderRadius: [5, 5, 0, 0],
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(45, 212, 191, 0.9)' },
            { offset: 1, color: 'rgba(45, 212, 191, 0.22)' }
          ])
        },
        data: days.map((d) => d.deepBlocks)
      },
      {
        name: '睡眠时长(h)',
        type: 'line',
        smooth: true,
        symbolSize: 6,
        itemStyle: { color: '#a78bfa' },
        lineStyle: { width: 2.5, color: '#a78bfa' },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(167, 139, 250, 0.22)' },
            { offset: 1, color: 'rgba(167, 139, 250, 0.01)' }
          ])
        },
        data: days.map((d) => d.sleepHours ?? null)
      },
      {
        name: '华为睡眠分',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        symbolSize: 5,
        itemStyle: { color: '#38bdf8' },
        lineStyle: { width: 2, type: 'dashed', color: '#38bdf8' },
        data: days.map((d) => d.sleepScore ?? null)
      }
    ]
  })
}

watch(selectedDate, () => {
  void loadDayAndWeekly()
})

onMounted(() => {
  void loadDayAndWeekly()
  if (chartEl.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      chart?.resize()
    })
    resizeObserver.observe(chartEl.value)
  }
})

onUnmounted(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="wellness-page">
    <!-- 极简单行顶栏 -->
    <header class="w-header">
      <div class="wh-left">
        <h2 class="wh-title">睡眠与饮食</h2>
        <span class="boya-mono wh-date">{{ dateDisplay }}</span>
        <span v-if="autoSavedAt" class="boya-mono wh-saved">
          <Check :size="12" /> {{ autoSavedAt }} 已自动保存
        </span>
      </div>

      <div class="wh-right">
        <div class="date-switcher">
          <button type="button" class="ds-btn" title="前一天" @click="shiftDate(-1)">
            <ChevronLeft :size="15" />
          </button>
          <button
            type="button"
            class="ds-today boya-mono"
            :class="{ active: isToday }"
            @click="selectedDate = todayIso()"
          >
            {{ isToday ? '今天' : selectedDate }}
          </button>
          <button type="button" class="ds-btn" title="后一天" @click="shiftDate(1)">
            <ChevronRight :size="15" />
          </button>
        </div>

        <input
          ref="fileInputRef"
          type="file"
          accept=".zip,.json"
          style="display: none"
          @change="handleFileChange"
        />
        <n-button size="small" secondary type="info" :loading="importingHuawei" @click="triggerFileUpload">
          <template #icon><Upload :size="13" /></template>
          导入华为 ZIP / JSON
        </n-button>
      </div>
    </header>

    <!-- 双栏极简工作区：零框中框，仅内部细分割线 -->
    <div class="wellness-grid">
      <!-- 左栏：今日状态记录卡 -->
      <n-spin :show="loading" class="card-spin">
        <div class="boya-card log-card">
          <!-- 无边框顶部核心读数条 -->
          <div class="summary-strip">
            <div class="sum-block">
              <div class="sum-kicker">
                <span class="dot" :class="sleepStatus.tone" />
                昨晚睡眠 · {{ sleepStatus.label }}
              </div>
              <div class="sum-val-row">
                <span class="sum-val boya-mono">
                  {{ sleepHours !== null && sleepHours !== undefined ? sleepHours.toFixed(1) : '--' }}
                </span>
                <span class="sum-unit">h</span>
                <span v-if="form.sleep?.deepMinutes" class="boya-mono sum-sub">
                  深睡 {{ Math.round(form.sleep.deepMinutes) }}m
                </span>
              </div>
            </div>

            <div class="sum-sep" />

            <div class="sum-block">
              <div class="sum-kicker">防晕碳稳态</div>
              <div class="sum-val-row">
                <span class="sum-val boya-mono" style="color: #5eead4">{{ stabilityScore }}</span>
                <span class="sum-unit">分</span>
                <n-tag size="tiny" :bordered="false" :type="stabilityBadge.color" style="margin-left: 6px">
                  {{ stabilityBadge.text }}
                </n-tag>
              </div>
            </div>
          </div>

          <!-- 分区 1: 睡眠作息 -->
          <div class="log-section">
            <div class="sec-title">
              <Moon :size="14" color="#a78bfa" /> 昨晚作息与时长
            </div>

            <div class="sleep-time-bar">
              <div class="time-field">
                <span class="tf-lbl">几点睡</span>
                <n-time-picker
                  :formatted-value="form.sleep?.bedtime || null"
                  value-format="HH:mm"
                  format="HH:mm"
                  size="small"
                  clearable
                  :minutes="[0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55]"
                  :actions="['clear', 'confirm']"
                  placeholder="23:30"
                  @update:formatted-value="(v: string | null) => onBedWakeChange('bedtime', v || '')"
                />
              </div>
              <span class="tf-arrow">→</span>
              <div class="time-field">
                <span class="tf-lbl">几点起</span>
                <n-time-picker
                  :formatted-value="form.sleep?.wakeTime || null"
                  value-format="HH:mm"
                  format="HH:mm"
                  size="small"
                  clearable
                  :minutes="[0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55]"
                  :actions="['clear', 'confirm']"
                  placeholder="07:00"
                  @update:formatted-value="(v: string | null) => onBedWakeChange('wakeTime', v || '')"
                />
              </div>
              <div class="step-pair">
                <button type="button" class="step-btn boya-mono" title="减少 0.5h" @click="stepSleepHours(-0.5)">
                  <Minus :size="12" />0.5h
                </button>
                <button type="button" class="step-btn boya-mono" title="增加 0.5h" @click="stepSleepHours(0.5)">
                  <Plus :size="12" />0.5h
                </button>
              </div>
            </div>

            <div class="two-col">
              <div class="col-item">
                <span class="field-lbl">午休</span>
                <div class="seg-track">
                  <button
                    type="button"
                    class="seg-btn"
                    :class="{ active: (form.sleep?.nap || 'NONE') === 'NONE' }"
                    @click="setNap('NONE')"
                  >
                    无
                  </button>
                  <button
                    type="button"
                    class="seg-btn"
                    :class="{ active: form.sleep?.nap === 'SHORT_20' }"
                    @click="setNap('SHORT_20')"
                  >
                    20m 小睡
                  </button>
                  <button
                    type="button"
                    class="seg-btn"
                    :class="{ active: form.sleep?.nap === 'LONG_40' }"
                    @click="setNap('LONG_40')"
                  >
                    40m+
                  </button>
                </div>
              </div>
              <div class="col-item score-col">
                <span class="field-lbl">手表分（可选）</span>
                <n-input-number
                  v-model:value="form.sleep!.sleepScore"
                  :min="0"
                  :max="100"
                  size="small"
                  placeholder="0-100"
                  @blur="persistWellness(true)"
                />
              </div>
            </div>
          </div>

          <!-- 分区 2: 三餐与咖啡因 -->
          <div class="log-section">
            <div class="sec-title">
              <Utensils :size="14" color="#2dd4bf" /> 饮食与防晕碳
            </div>

            <div class="col-item">
              <span class="field-lbl">午餐构成（影响 14:00 专注状态）</span>
              <div class="seg-track">
                <button
                  type="button"
                  class="seg-btn"
                  :class="{ active: (form.diet?.lunch || 'BALANCED') === 'BALANCED' }"
                  @click="setDiet('lunch', 'BALANCED')"
                >
                  蛋白均衡
                </button>
                <button
                  type="button"
                  class="seg-btn danger"
                  :class="{ active: form.diet?.lunch === 'HIGH_CARB' }"
                  @click="setDiet('lunch', 'HIGH_CARB')"
                >
                  高碳重油
                </button>
                <button
                  type="button"
                  class="seg-btn"
                  :class="{ active: form.diet?.lunch === 'LIGHT' }"
                  @click="setDiet('lunch', 'LIGHT')"
                >
                  轻食简餐
                </button>
              </div>
            </div>

            <div class="two-col">
              <div class="col-item">
                <span class="field-lbl">早餐</span>
                <div class="seg-track">
                  <button
                    type="button"
                    class="seg-btn"
                    :class="{ active: (form.diet?.breakfast || 'ATE') === 'ATE' }"
                    @click="setDiet('breakfast', 'ATE')"
                  >
                    按时吃
                  </button>
                  <button
                    type="button"
                    class="seg-btn warn"
                    :class="{ active: form.diet?.breakfast === 'SKIPPED' }"
                    @click="setDiet('breakfast', 'SKIPPED')"
                  >
                    未吃
                  </button>
                </div>
              </div>
              <div class="col-item">
                <span class="field-lbl">晚餐</span>
                <div class="seg-track">
                  <button
                    type="button"
                    class="seg-btn"
                    :class="{ active: (form.diet?.dinner || 'NORMAL') === 'NORMAL' }"
                    @click="setDiet('dinner', 'NORMAL')"
                  >
                    清淡
                  </button>
                  <button
                    type="button"
                    class="seg-btn warn"
                    :class="{ active: form.diet?.dinner === 'HEAVY_LATE' }"
                    @click="setDiet('dinner', 'HEAVY_LATE')"
                  >
                    重油偏晚
                  </button>
                </div>
              </div>
            </div>

            <div class="col-item">
              <span class="field-lbl">咖啡因</span>
              <div class="seg-track">
                <button
                  type="button"
                  class="seg-btn"
                  :class="{ active: (form.diet?.caffeine || 'NONE') === 'NONE' }"
                  @click="setDiet('caffeine', 'NONE')"
                >
                  无咖啡因
                </button>
                <button
                  type="button"
                  class="seg-btn"
                  :class="{ active: form.diet?.caffeine === 'BEFORE_14' }"
                  @click="setDiet('caffeine', 'BEFORE_14')"
                >
                  14:00 前
                </button>
                <button
                  type="button"
                  class="seg-btn danger"
                  :class="{ active: form.diet?.caffeine === 'AFTER_14' }"
                  @click="setDiet('caffeine', 'AFTER_14')"
                >
                  14:00 后（防浅睡）
                </button>
              </div>
            </div>
          </div>

          <!-- 分区 3: 微习惯 -->
          <div class="log-section compact-bottom">
            <div class="habit-row">
              <button
                type="button"
                class="habit-pill"
                :class="{ on: form.diet?.hydrated }"
                @click="setDiet('hydrated', !form.diet?.hydrated)"
              >
                <Droplets :size="13" />
                饮水 ≥1.5L
              </button>
              <button
                type="button"
                class="habit-pill"
                :class="{ on: form.diet?.veggiesFruit }"
                @click="setDiet('veggiesFruit', !form.diet?.veggiesFruit)"
              >
                <Utensils :size="13" />
                足量蔬果
              </button>
              <button
                type="button"
                class="habit-pill"
                :class="{ on: form.diet?.walked }"
                @click="setDiet('walked', !form.diet?.walked)"
              >
                <Footprints :size="13" />
                餐后散步
              </button>
            </div>
          </div>

          <!-- 底部动态精力波段建议 -->
          <div class="energy-forecast">
            <div class="ef-title">今日精力波段建议</div>
            <div v-for="item in energyAdvice" :key="item.label" class="ef-row">
              <span class="ef-tag" :class="item.tone">{{ item.label }}</span>
              <span class="ef-text">{{ item.text }}</span>
            </div>
          </div>
        </div>
      </n-spin>

      <!-- 右栏：7 日趋势与复盘卡 -->
      <div class="boya-card trend-card">
        <div class="trend-top">
          <div class="kpi-row">
            <div class="kpi-item">
              <div class="kpi-num boya-mono" style="color: #a78bfa">
                {{ weekly?.avgSleepHours ? `${weekly.avgSleepHours}h` : '--' }}
              </div>
              <div class="kpi-lbl">7 日均睡</div>
            </div>
            <div class="kpi-item">
              <div class="kpi-num boya-mono" style="color: #7dd3fc">
                {{ weekly?.avgSleepScore ? `${weekly.avgSleepScore}` : '--' }}
              </div>
              <div class="kpi-lbl">华为均分</div>
            </div>
            <div class="kpi-item">
              <div class="kpi-num boya-mono" style="color: #fbbf24">
                {{ weekly?.carbCrashDays ?? 0 }} 天
              </div>
              <div class="kpi-lbl">高碳犯困</div>
            </div>
            <div class="kpi-item">
              <div class="kpi-num boya-mono" style="color: #fda4af">
                {{ weekly?.lateCaffeineDays ?? 0 }} 天
              </div>
              <div class="kpi-lbl">14后咖啡</div>
            </div>
          </div>

          <n-button circle size="tiny" quaternary title="刷新周度趋势" @click="loadDayAndWeekly">
            <template #icon><RefreshCw :size="13" /></template>
          </n-button>
        </div>

        <!-- 7 天轻量选择条 -->
        <div v-if="weekly" class="week-strip">
          <button
            v-for="d in weekly.days"
            :key="d.date"
            type="button"
            class="wd-pill"
            :class="{ selected: d.date === selectedDate }"
            @click="selectedDate = d.date"
          >
            <span class="boya-mono wd-d">{{ d.date.slice(5) }}</span>
            <span class="boya-mono wd-h" :class="dayDotTone(d)">
              {{ d.sleepHours !== null && d.sleepHours !== undefined ? `${d.sleepHours}h` : '--' }}
            </span>
            <span class="wd-dots">
              <i v-if="d.lunch === 'HIGH_CARB'" class="tiny-dot amber" title="高碳水犯困" />
              <i v-if="d.caffeine === 'AFTER_14'" class="tiny-dot rose" title="14:00 后咖啡" />
            </span>
          </button>
        </div>

        <!-- 呼吸感大图表 -->
        <div ref="chartEl" class="chart-wrap" />

        <!-- 简洁底部诊断与 AI 调优 -->
        <div class="insight-footer">
          <ul class="if-list">
            <li v-for="(line, i) in (weekly?.insights || [])" :key="i">{{ line }}</li>
          </ul>
          <n-button
            size="small"
            secondary
            type="primary"
            style="flex-shrink: 0"
            @click="agentStore.openWithFocus('WELLNESS', { weekly, today: form, date: selectedDate }, '请结合近 7 天睡眠、饮食与专注块帮我调优明天作息')"
          >
            <template #icon><Sparkles :size="13" /></template>
            AI 调优作息
          </n-button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.wellness-page {
  height: calc(100vh - 92px);
  min-height: 620px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.w-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  flex-shrink: 0;
}

.wh-left,
.wh-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.wh-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #f8fafc;
}

.wh-date {
  font-size: 12px;
  color: var(--text-secondary);
}

.wh-saved {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: #5eead4;
}

.date-switcher {
  display: inline-flex;
  align-items: center;
  border-radius: 999px;
  background: rgba(15, 23, 42, 0.72);
  border: 1px solid rgba(148, 163, 184, 0.18);
  padding: 2px;
}

.ds-btn,
.ds-today {
  background: transparent;
  border: none;
  color: #cbd5e1;
  cursor: pointer;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 999px;
}

.ds-btn {
  width: 24px;
  height: 24px;
}

.ds-btn:hover {
  background: rgba(148, 163, 184, 0.14);
}

.ds-today {
  padding: 2px 10px;
  font-size: 11.5px;
}

.ds-today.active {
  color: #5eead4;
  font-weight: 600;
}

/* 只有两张主卡片 */
.wellness-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 460px minmax(0, 1fr);
  gap: 16px;
}

.card-spin {
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.card-spin :deep(.n-spin-container),
.card-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.log-card,
.trend-card {
  flex: 1;
  min-height: 0;
  padding: 20px 22px;
  display: flex;
  flex-direction: column;
}

.log-card {
  justify-content: flex-start;
  gap: 16px;
  overflow-y: auto;
  background:
    radial-gradient(circle at top left, rgba(167, 139, 250, 0.08), transparent 46%),
    var(--bg-card);
}

.trend-card {
  justify-content: flex-start;
  gap: 14px;
  background:
    radial-gradient(circle at top right, rgba(45, 212, 191, 0.07), transparent 48%),
    var(--bg-card);
}

/* 左栏顶部无框读数条 */
.summary-strip {
  display: flex;
  align-items: center;
  gap: 14px;
  padding-bottom: 2px;
}

.sum-block {
  flex: 1;
  min-width: 0;
}

.sum-sep {
  width: 1px;
  height: 40px;
  background: rgba(148, 163, 184, 0.14);
  flex-shrink: 0;
}

.sum-kicker {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 3px;
}

.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}

.dot.teal { background: #2dd4bf; }
.dot.sky { background: #38bdf8; }
.dot.rose { background: #f43f5e; }
.dot.neutral { background: #64748b; }

.sum-val-row {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-wrap: nowrap;
}

.sum-val {
  font-size: 28px;
  font-weight: 700;
  line-height: 1.05;
  color: #f8fafc;
}

.sum-unit {
  font-size: 12.5px;
  color: var(--text-secondary);
}

.sum-sub {
  font-size: 11px;
  color: #a78bfa;
  margin-left: 6px;
}

/* 仅用极细顶部分割线分隔区块，不再套盒子 */
.log-section {
  border-top: 1px solid rgba(148, 163, 184, 0.1);
  padding-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.log-section.compact-bottom {
  padding-top: 12px;
}

.sec-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
}

.sleep-time-bar {
  display: flex;
  align-items: flex-end;
  gap: 8px;
}

.time-field {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.tf-lbl,
.field-lbl {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.tf-arrow {
  color: var(--text-secondary);
  padding-bottom: 6px;
  font-size: 13px;
}

.step-pair {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}

.step-btn {
  height: 32px;
  padding: 0 8px;
  display: inline-flex;
  align-items: center;
  gap: 2px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.18);
  background: rgba(15, 23, 42, 0.72);
  color: #cbd5e1;
  font-size: 11.5px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.step-btn:hover {
  border-color: #a78bfa;
  color: #f8fafc;
}

.two-col {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  align-items: end;
}

.col-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.seg-track {
  display: flex;
  gap: 3px;
  padding: 3px;
  border-radius: 9px;
  background: rgba(10, 15, 25, 0.78);
  border: 1px solid rgba(148, 163, 184, 0.12);
}

.seg-btn {
  flex: 1;
  min-width: 0;
  padding: 5px 6px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: #94a3b8;
  font-size: 12px;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.15s ease;
}

.seg-btn:hover {
  color: #e2e8f0;
}

.seg-btn.active {
  background: rgba(45, 212, 191, 0.18);
  border-color: rgba(45, 212, 191, 0.5);
  color: #f8fafc;
  font-weight: 600;
}

.seg-btn.warn.active {
  background: rgba(245, 158, 11, 0.16);
  border-color: rgba(245, 158, 11, 0.5);
  color: #fde68a;
}

.seg-btn.danger.active {
  background: rgba(244, 63, 94, 0.16);
  border-color: rgba(244, 63, 94, 0.5);
  color: #fecdd3;
}

.habit-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.habit-pill {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 32px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.16);
  background: rgba(10, 15, 25, 0.6);
  color: #94a3b8;
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.habit-pill.on {
  border-color: rgba(45, 212, 191, 0.48);
  background: rgba(45, 212, 191, 0.13);
  color: #5eead4;
  font-weight: 600;
}

.energy-forecast {
  margin-top: auto;
  border-top: 1px solid rgba(148, 163, 184, 0.1);
  padding-top: 14px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.ef-title {
  font-size: 12px;
  font-weight: 600;
  color: #e2e8f0;
  margin-bottom: 2px;
}

.ef-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 12px;
  line-height: 1.45;
}

.ef-tag {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 6px;
}

.ef-tag.teal {
  color: #5eead4;
  background: rgba(45, 212, 191, 0.12);
}

.ef-tag.amber {
  color: #fde68a;
  background: rgba(245, 158, 11, 0.14);
}

.ef-tag.rose {
  color: #fecdd3;
  background: rgba(244, 63, 94, 0.14);
}

.ef-tag.sky {
  color: #7dd3fc;
  background: rgba(56, 189, 248, 0.12);
}

.ef-text {
  color: #94a3b8;
}

/* 右栏 7 日趋势 */
.trend-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
}

.kpi-row {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.kpi-num {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.15;
}

.kpi-lbl {
  font-size: 11px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.week-strip {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 6px;
}

.wd-pill {
  padding: 7px 4px;
  border-radius: 9px;
  border: 1px solid rgba(148, 163, 184, 0.11);
  background: rgba(10, 15, 25, 0.52);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.wd-pill:hover {
  border-color: rgba(45, 212, 191, 0.35);
}

.wd-pill.selected {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.1);
}

.wd-d {
  font-size: 10.5px;
  color: var(--text-secondary);
}

.wd-h {
  font-size: 12px;
  font-weight: 600;
  color: #94a3b8;
}

.wd-h.good { color: #5eead4; }
.wd-h.warn { color: #fde68a; }
.wd-h.low { color: #fda4af; }

.wd-dots {
  display: flex;
  gap: 4px;
  height: 6px;
}

.tiny-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
}

.tiny-dot.amber { background: #f59e0b; }
.tiny-dot.rose { background: #f43f5e; }

.chart-wrap {
  flex: 1;
  width: 100%;
  min-height: 260px;
}

.insight-footer {
  border-top: 1px solid rgba(148, 163, 184, 0.1);
  padding-top: 12px;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 14px;
}

.if-list {
  margin: 0;
  padding-left: 16px;
  font-size: 12.5px;
  color: #cbd5e1;
  line-height: 1.6;
}

@media (max-width: 1120px) {
  .wellness-page {
    height: auto;
    min-height: calc(100vh - 92px);
  }

  .wellness-grid {
    grid-template-columns: 1fr;
  }

  .kpi-row {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
