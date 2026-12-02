<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { useMessage } from 'naive-ui'
import {
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  ChevronUp,
  Feather,
  Flame,
  Maximize2,
  Minimize2,
  Moon,
  RefreshCw,
  Save,
  Sparkles,
  Utensils,
  Watch
} from 'lucide-vue-next'
import { api } from '@/api'
import type { JournalCalendarItem, JournalView, WellnessPayload } from '@/types'

const route = useRoute()
const message = useMessage()

function getStudyToday(): string {
  const now = new Date(Date.now() - 4 * 3600 * 1000)
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(now)
  return parts
}

const todayStr = getStudyToday()
const selectedDate = ref<string>((route.query.date as string) || todayStr)
const viewYear = ref<number>(Number(selectedDate.value.slice(0, 4)))
const viewMonth = ref<number>(Number(selectedDate.value.slice(5, 7))) // 1..12

const calendarItems = ref<JournalCalendarItem[]>([])
const journalView = ref<JournalView | null>(null)
const zenMode = ref(false)
const lastSavedAt = ref('')

const title = ref('')
const content = ref('')
const moodScore = ref<number | null>(null)
const energyScore = ref<number | null>(null)
const saving = ref(false)

// V2 睡眠与脑力饮食微录（3秒睡眠 + 5秒饮食）
const wellnessExpanded = ref(true)
const savingWellness = ref(false)
const sleepSource = ref<'MANUAL_QUICK' | 'HUAWEI_IMPORT'>('MANUAL_QUICK')
const sleepHours = ref<number>(7.5)
const sleepScore = ref<number | null>(null)
const napMode = ref<'NONE' | 'SHORT_20' | 'LONG_40'>('NONE')
const huaweiDeepMin = ref<number | null>(null)
const huaweiBedWake = ref<string>('')
const loadedSleepExtras = ref<NonNullable<WellnessPayload['sleep']>>({})

const dietBreakfast = ref<'ATE' | 'SKIPPED'>('ATE')
const dietLunch = ref<'BALANCED' | 'HIGH_CARB' | 'LIGHT'>('BALANCED')
const dietDinner = ref<'NORMAL' | 'HEAVY_LATE'>('NORMAL')
const dietCaffeine = ref<'NONE' | 'BEFORE_14' | 'AFTER_14'>('NONE')
const dietHydrated = ref(true)
const dietVeggies = ref(true)
const dietWalked = ref(false)

const activeMonthKey = computed(
  () => `${viewYear.value}-${String(viewMonth.value).padStart(2, '0')}`
)

const calendarMap = computed(() => {
  const map = new Map<string, JournalCalendarItem>()
  for (const item of calendarItems.value) {
    map.set(item.date, item)
  }
  return map
})

const monthCells = computed(() => {
  const firstDay = new Date(viewYear.value, viewMonth.value - 1, 1)
  const daysInMonth = new Date(viewYear.value, viewMonth.value, 0).getDate()
  const leadEmpty = (firstDay.getDay() + 6) % 7 // 周一=0
  const cells: ({ date: string; day: number; item?: JournalCalendarItem } | null)[] = []
  for (let i = 0; i < leadEmpty; i++) cells.push(null)
  for (let d = 1; d <= daysInMonth; d++) {
    const dateStr = `${activeMonthKey.value}-${String(d).padStart(2, '0')}`
    cells.push({ date: dateStr, day: d, item: calendarMap.value.get(dateStr) })
  }
  return cells
})

const dateDisplay = computed(() => {
  const [y, m, d] = selectedDate.value.split('-').map(Number)
  const dt = new Date(y, m - 1, d)
  const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return {
    day: String(d).padStart(2, '0'),
    yearMonth: `${y} 年 ${m} 月`,
    weekday: weekdays[dt.getDay()],
    isToday: selectedDate.value === todayStr
  }
})

const wordCount = computed(() => content.value.replace(/\s+/g, '').length)

const moodOptions = [
  { score: 1, emoji: '🌧️', label: '承压' },
  { score: 2, emoji: '🌥️', label: '略闷' },
  { score: 3, emoji: '🌿', label: '平静' },
  { score: 4, emoji: '✨', label: '顺畅' },
  { score: 5, emoji: '🔥', label: '高燃' }
]

const energyOptions = [
  { score: 1, emoji: '🪫', label: '见底' },
  { score: 2, emoji: '🔋', label: '偏低' },
  { score: 3, emoji: '⚡', label: '够用' },
  { score: 4, emoji: '🌟', label: '充沛' },
  { score: 5, emoji: '🚀', label: '拉满' }
]

const promptChips = [
  { label: '今天最通透的一刻', insert: '【今日通透】\n' },
  { label: '卡壳 / 分心复盘', insert: '【卡壳与调整】\n' },
  { label: '留给明早 8:30 的自己', insert: '【明早 8:30 第一件事】\n' },
  { label: '生活小确幸', insert: '【生活随记】\n' }
]

function shiftMonth(delta: number) {
  let m = viewMonth.value + delta
  let y = viewYear.value
  if (m < 1) {
    m = 12
    y--
  } else if (m > 12) {
    m = 1
    y++
  }
  viewYear.value = y
  viewMonth.value = m
}

function jumpToday() {
  selectedDate.value = todayStr
  viewYear.value = Number(todayStr.slice(0, 4))
  viewMonth.value = Number(todayStr.slice(5, 7))
}

function appendPrompt(snippet: string) {
  const prefix = content.value && !content.value.endsWith('\n') ? '\n\n' : ''
  content.value += prefix + snippet
}

async function loadJournalForDate() {
  const jv = await api.getJournal(selectedDate.value)
  journalView.value = jv
  title.value = jv.entry?.title || ''
  content.value = jv.entry?.content || ''
  moodScore.value = jv.entry?.moodScore ?? null
  energyScore.value = jv.entry?.energyScore ?? null
  lastSavedAt.value = jv.entry?.updatedAt ? jv.entry.updatedAt.slice(11, 16) : ''

  const wp = (jv.entry?.dietPayload || {}) as WellnessPayload
  loadedSleepExtras.value = wp.sleep || {}
  sleepSource.value = wp.sleep?.source === 'HUAWEI_IMPORT' ? 'HUAWEI_IMPORT' : 'MANUAL_QUICK'
  sleepHours.value = typeof wp.sleep?.durationHours === 'number' ? wp.sleep.durationHours : 7.5
  sleepScore.value = typeof wp.sleep?.sleepScore === 'number' ? wp.sleep.sleepScore : null
  napMode.value = wp.sleep?.nap || 'NONE'
  huaweiDeepMin.value = typeof wp.sleep?.deepMinutes === 'number' ? wp.sleep.deepMinutes : null
  huaweiBedWake.value =
    wp.sleep?.bedtime && wp.sleep?.wakeTime ? `${wp.sleep.bedtime} ~ ${wp.sleep.wakeTime}` : ''

  dietBreakfast.value = wp.diet?.breakfast || 'ATE'
  dietLunch.value = wp.diet?.lunch || 'BALANCED'
  dietDinner.value = wp.diet?.dinner || 'NORMAL'
  dietCaffeine.value = wp.diet?.caffeine || 'NONE'
  dietHydrated.value = wp.diet?.hydrated ?? true
  dietVeggies.value = wp.diet?.veggiesFruit ?? true
  dietWalked.value = wp.diet?.walked ?? false
}

function buildWellnessPayload(): WellnessPayload {
  return {
    sleep: {
      ...loadedSleepExtras.value,
      source: sleepSource.value,
      durationHours: sleepHours.value,
      sleepScore: sleepScore.value,
      nap: napMode.value
    },
    diet: {
      breakfast: dietBreakfast.value,
      lunch: dietLunch.value,
      dinner: dietDinner.value,
      caffeine: dietCaffeine.value,
      hydrated: dietHydrated.value,
      veggiesFruit: dietVeggies.value,
      walked: dietWalked.value
    }
  }
}

function generateShutdownTemplate() {
  const snap = displaySnapshot.value
  const summaryLine = snap
    ? `自主输出 ${snap.deepBlocks} 块 · FSRS 复习 ${snap.fsrsReviewed} 次（留存 ${Math.round((snap.recallRate || 0) * 100)}%）· 英语 ${snap.englishStudyMinutes || 0} 分钟 · 睡眠 ${sleepHours.value}h`
    : `睡眠 ${sleepHours.value}h`
  const block = [
    `【晚间 1 分钟收官 · ${selectedDate.value}】`,
    `今日客观战绩：${summaryLine}`,
    `1. 今日最关键的一个突破：`,
    `2. 明早 08:30 坐下第一件要啃的事：`,
    `3. 合上本子，23:00 安心入睡，不把焦虑带到明天。`
  ].join('\n')
  appendPrompt(block)
  if (!title.value.trim()) {
    title.value = `${selectedDate.value.slice(5)} 晚间收官复盘`
  }
  message.success('已填入晚间收官清单，补两句就能安心睡觉')
}

async function saveWellnessOnly() {
  if (savingWellness.value) return
  savingWellness.value = true
  try {
    await api.saveDailyWellness(selectedDate.value, buildWellnessPayload())
    message.success('今日睡眠与脑力饮食已记录')
  } finally {
    savingWellness.value = false
  }
}

async function loadCalendar() {
  calendarItems.value = await api.getJournalCalendar(activeMonthKey.value)
}

async function save() {
  if (saving.value) return
  saving.value = true
  try {
    await api.saveDailyWellness(selectedDate.value, buildWellnessPayload())
    journalView.value = await api.saveJournal(selectedDate.value, {
      title: title.value,
      content: content.value,
      moodScore: moodScore.value,
      energyScore: energyScore.value
    })
    lastSavedAt.value = new Intl.DateTimeFormat('zh-CN', {
      timeZone: 'Asia/Shanghai',
      hour12: false,
      hour: '2-digit',
      minute: '2-digit'
    }).format(new Date())
    await loadCalendar()
    message.success('随笔已保存，今日战绩已定格')
  } finally {
    saving.value = false
  }
}

async function syncSnapshot() {
  journalView.value = await api.syncJournalSnapshot(selectedDate.value)
  message.success('已同步最新战绩')
}

function onGlobalKeydown(e: KeyboardEvent) {
  if ((e.ctrlKey || e.metaKey) && (e.key === 's' || e.key === 'S')) {
    e.preventDefault()
    void save()
  }
}

const displaySnapshot = computed(() => journalView.value?.liveSnapshot || journalView.value?.entry?.studySnapshot)

watch(
  () => route.query.date,
  (d) => {
    if (typeof d === 'string' && d) {
      selectedDate.value = d
      viewYear.value = Number(d.slice(0, 4))
      viewMonth.value = Number(d.slice(5, 7))
    }
  }
)

watch(selectedDate, loadJournalForDate)
watch(activeMonthKey, loadCalendar)

onMounted(async () => {
  window.addEventListener('keydown', onGlobalKeydown)
  await Promise.all([loadJournalForDate(), loadCalendar()])
})

onUnmounted(() => {
  window.removeEventListener('keydown', onGlobalKeydown)
})
</script>

<template>
  <div class="journal-layout" :class="{ 'zen-mode': zenMode }">
    <!-- 左栏：精致迷你月历 + 时光轴 -->
    <aside v-if="!zenMode" class="boya-card cal-side">
      <div class="cal-nav">
        <button class="icon-btn" @click="shiftMonth(-1)" title="上个月">
          <ChevronLeft :size="15" />
        </button>
        <div class="cal-month-title boya-mono">{{ viewYear }} 年 {{ viewMonth }} 月</div>
        <button class="icon-btn" @click="shiftMonth(1)" title="下个月">
          <ChevronRight :size="15" />
        </button>
      </div>

      <div class="weekday-row">
        <span v-for="w in ['一', '二', '三', '四', '五', '六', '日']" :key="w">{{ w }}</span>
      </div>

      <div class="mini-cal-grid">
        <template v-for="(cell, idx) in monthCells" :key="idx">
          <div v-if="!cell" class="cal-cell pad" />
          <button
            v-else
            class="cal-cell"
            :class="{
              selected: cell.date === selectedDate,
              today: cell.date === todayStr,
              written: Boolean(cell.item?.hasContent)
            }"
            @click="selectedDate = cell.date"
          >
            <span>{{ cell.day }}</span>
            <i v-if="cell.item?.hasContent" class="written-dot" />
          </button>
        </template>
      </div>

      <div class="cal-quick-row">
        <n-button size="tiny" quaternary @click="jumpToday">回到今天</n-button>
        <span class="boya-mono count-chip">本月 {{ calendarItems.filter((i) => i.hasContent).length }} 篇</span>
      </div>

      <div class="timeline-divider">本月随笔印记</div>

      <div class="timeline-list">
        <div
          v-for="item in calendarItems"
          :key="item.date"
          class="tl-item"
          :class="{ active: item.date === selectedDate }"
          @click="selectedDate = item.date"
        >
          <div class="tl-head">
            <span class="boya-mono tl-date">{{ item.date.slice(5) }}</span>
            <span v-if="item.moodScore" class="tl-mood">
              {{ moodOptions.find((m) => m.score === item.moodScore)?.emoji }}
            </span>
          </div>
          <div class="tl-excerpt">{{ item.title || item.excerpt || '（空白随笔）' }}</div>
        </div>
        <div v-if="calendarItems.length === 0" class="tl-empty">
          <Feather :size="20" style="opacity: 0.45; margin-bottom: 6px" />
          <div>每一段备考的夜晚，都值得留一盏灯</div>
        </div>
      </div>
    </aside>

    <!-- 右栏：沉浸式无框书页写作画布 -->
    <section class="boya-card paper-canvas">
      <!-- 顶部手账风日期头 + 禅模式按钮 -->
      <div class="paper-header">
        <div class="date-hero">
          <div class="big-day boya-mono">{{ dateDisplay.day }}</div>
          <div class="date-meta">
            <div class="ym-line">
              <span>{{ dateDisplay.yearMonth }}</span>
              <span class="wk-pill">{{ dateDisplay.weekday }}</span>
              <n-tag v-if="dateDisplay.isToday" size="tiny" type="success" :bordered="false" round>今天</n-tag>
            </div>
            <div class="sub-quote">把脑子里的缓存倒空，轻装迎接明早 8:30</div>
          </div>
        </div>

        <div class="paper-actions">
          <span v-if="lastSavedAt" class="saved-badge boya-mono">已定格 {{ lastSavedAt }}</span>
          <n-button size="small" quaternary @click="syncSnapshot" title="刷新当日最新战绩">
            <template #icon><RefreshCw :size="14" /></template>
          </n-button>
          <n-button size="small" quaternary @click="zenMode = !zenMode" :title="zenMode ? '退出禅模式' : '沉浸禅模式'">
            <template #icon>
              <Minimize2 v-if="zenMode" :size="14" />
              <Maximize2 v-else :size="14" />
            </template>
            {{ zenMode ? '退出专注' : '禅模式' }}
          </n-button>
        </div>
      </div>

      <!-- 4 格精致客观战绩徽章条 -->
      <div class="stats-strip" v-if="displaySnapshot">
        <div class="stat-tile accent">
          <span class="st-label">自主输出</span>
          <span class="st-val boya-mono">{{ displaySnapshot.deepBlocks }} 块</span>
        </div>
        <div class="stat-tile">
          <span class="st-label">FSRS 刷卡</span>
          <span class="st-val boya-mono">
            {{ displaySnapshot.fsrsReviewed }} 张 · {{ Math.round((displaySnapshot.recallRate || 0) * 100) }}%
          </span>
        </div>
        <div class="stat-tile">
          <span class="st-label">英语专注</span>
          <span class="st-val boya-mono">{{ displaySnapshot.englishStudyMinutes || 0 }} 分钟</span>
        </div>
        <div class="stat-tile">
          <span class="st-label">今日热力</span>
          <span class="st-val boya-mono">
            <Flame :size="13" style="vertical-align: -2px; color: #2dd4bf" /> Lv.{{ displaySnapshot.heatmapLevel }}
          </span>
        </div>
      </div>

      <!-- 轻量化无框标题与正文写作区 -->
      <div class="writing-sheet">
        <input
          v-model="title"
          class="seamless-title"
          placeholder="给今天起一个轻巧的标题（可选）…"
        />

        <!-- 破冰灵感小胶囊 -->
        <div class="prompt-bar">
          <Sparkles :size="12" style="color: #5eead4; opacity: 0.75" />
          <button
            v-for="chip in promptChips"
            :key="chip.label"
            class="prompt-chip"
            @click="appendPrompt(chip.insert)"
          >
            + {{ chip.label }}
          </button>
          <button
            class="prompt-chip"
            style="border-color: rgba(45, 212, 191, 0.45); color: #5eead4"
            @click="generateShutdownTemplate"
          >
            ✨ 1 分钟晚间收官
          </button>
        </div>

        <textarea
          v-model="content"
          class="seamless-body"
          placeholder="此刻脑子里盘旋着什么？可以是高数突然打通的一个思路、英语卡壳的词、也可以是今晚的一阵风和一点情绪……"
        />
      </div>

      <!-- 底部情绪/精力胶囊 + 保存栏 -->
      <div class="paper-footer">
        <div class="feelings-wrap">
          <div class="pill-group">
            <span class="pg-label">心情</span>
            <button
              v-for="m in moodOptions"
              :key="m.score"
              class="feel-pill"
              :class="{ active: moodScore === m.score }"
              @click="moodScore = moodScore === m.score ? null : m.score"
            >
              <span>{{ m.emoji }}</span>
              <span>{{ m.label }}</span>
            </button>
          </div>

          <div class="pill-group">
            <span class="pg-label">精力</span>
            <button
              v-for="e in energyOptions"
              :key="e.score"
              class="feel-pill energy"
              :class="{ active: energyScore === e.score }"
              @click="energyScore = energyScore === e.score ? null : e.score"
            >
              <span>{{ e.emoji }}</span>
              <span>{{ e.label }}</span>
            </button>
          </div>
        </div>

        <div class="save-cluster">
          <span class="word-counter boya-mono">{{ wordCount }} 字 · Ctrl+S</span>
          <n-button type="primary" :loading="saving" @click="save">
            <template #icon><Save :size="15" /></template>
            定格今日随笔
          </n-button>
        </div>
      </div>

      <!-- V2 睡眠（方案一 · 3秒微录）与脑力稳态饮食（5秒点选） -->
      <div class="wellness-panel">
        <div class="wp-head" @click="wellnessExpanded = !wellnessExpanded">
          <div class="wp-title">
            <Moon :size="14" color="#5eead4" />
            <span>睡眠与脑力饮食微录</span>
            <span v-if="sleepSource === 'HUAWEI_IMPORT'" class="hw-badge">
              <Watch :size="11" /> 华为手表精修
              <template v-if="huaweiDeepMin"> · 深睡 {{ huaweiDeepMin }}m</template>
              <template v-if="huaweiBedWake"> · {{ huaweiBedWake }}</template>
            </span>
          </div>
          <div class="wp-head-right">
            <n-button size="tiny" secondary type="primary" :loading="savingWellness" @click.stop="saveWellnessOnly">
              保存体能
            </n-button>
            <ChevronUp v-if="wellnessExpanded" :size="15" />
            <ChevronDown v-else :size="15" />
          </div>
        </div>

        <div v-show="wellnessExpanded" class="wp-body">
          <!-- 睡眠 3 秒条 -->
          <div class="wp-row">
            <span class="wp-label"><Moon :size="12" /> 睡眠</span>
            <div class="wp-controls">
              <div class="slider-box">
                <span class="boya-mono" style="color: #5eead4; min-width: 38px">{{ sleepHours.toFixed(1) }}h</span>
                <n-slider v-model:value="sleepHours" :min="4" :max="10.5" :step="0.5" style="width: 120px" />
              </div>
              <n-input-number
                v-model:value="sleepScore"
                size="tiny"
                :min="0"
                :max="100"
                placeholder="华为睡眠分"
                style="width: 132px"
              />
              <div class="mini-seg">
                <button :class="{ active: napMode === 'NONE' }" @click="napMode = 'NONE'">无午休</button>
                <button :class="{ active: napMode === 'SHORT_20' }" @click="napMode = 'SHORT_20'">午休20m</button>
                <button :class="{ active: napMode === 'LONG_40' }" @click="napMode = 'LONG_40'">午休40m+</button>
              </div>
            </div>
          </div>

          <!-- 脑力饮食 5 秒条 -->
          <div class="wp-row">
            <span class="wp-label"><Utensils :size="12" /> 饮食</span>
            <div class="wp-controls">
              <div class="mini-seg">
                <button :class="{ active: dietBreakfast === 'ATE' }" @click="dietBreakfast = 'ATE'">早餐吃了</button>
                <button :class="{ active: dietBreakfast === 'SKIPPED' }" @click="dietBreakfast = 'SKIPPED'">跳过早餐</button>
              </div>
              <div class="mini-seg">
                <button :class="{ active: dietLunch === 'BALANCED' }" @click="dietLunch = 'BALANCED'">午·蛋白均衡</button>
                <button class="warn-opt" :class="{ active: dietLunch === 'HIGH_CARB' }" @click="dietLunch = 'HIGH_CARB'">午·高碳水晕碳</button>
                <button :class="{ active: dietLunch === 'LIGHT' }" @click="dietLunch = 'LIGHT'">午·轻食</button>
              </div>
              <div class="mini-seg">
                <button :class="{ active: dietDinner === 'NORMAL' }" @click="dietDinner = 'NORMAL'">晚·正常</button>
                <button class="warn-opt" :class="{ active: dietDinner === 'HEAVY_LATE' }" @click="dietDinner = 'HEAVY_LATE'">过饱/夜宵</button>
              </div>
              <div class="mini-seg">
                <button :class="{ active: dietCaffeine === 'NONE' }" @click="dietCaffeine = 'NONE'">无咖啡因</button>
                <button :class="{ active: dietCaffeine === 'BEFORE_14' }" @click="dietCaffeine = 'BEFORE_14'">14点前</button>
                <button class="warn-opt" :class="{ active: dietCaffeine === 'AFTER_14' }" @click="dietCaffeine = 'AFTER_14'">14点后</button>
              </div>
              <label class="tiny-check"><input type="checkbox" v-model="dietHydrated" /> 饮水达标</label>
              <label class="tiny-check"><input type="checkbox" v-model="dietVeggies" /> 蔬果坚果</label>
              <label class="tiny-check"><input type="checkbox" v-model="dietWalked" /> 散步运动</label>
            </div>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.journal-layout {
  display: grid;
  grid-template-columns: 280px 1fr;
  gap: 18px;
  min-height: calc(100vh - 96px);
  align-items: stretch;
}

.journal-layout.zen-mode {
  grid-template-columns: minmax(0, 900px);
  justify-content: center;
}

/* 左侧迷你日历与时光轴 */
.cal-side {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.cal-nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.cal-month-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.icon-btn {
  width: 26px;
  height: 26px;
  border-radius: 7px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.5);
  color: var(--text-secondary);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  transition: all 0.15s ease;
}

.icon-btn:hover {
  color: #5eead4;
  border-color: rgba(45, 212, 191, 0.45);
}

.weekday-row {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  text-align: center;
  font-size: 11px;
  color: var(--text-secondary);
}

.mini-cal-grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 4px;
}

.cal-cell {
  position: relative;
  height: 32px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: #cbd5e1;
  font-size: 12px;
  cursor: pointer;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  transition: all 0.15s ease;
}

.cal-cell.pad {
  pointer-events: none;
}

.cal-cell:hover:not(.pad) {
  background: rgba(148, 163, 184, 0.12);
}

.cal-cell.today {
  border-color: rgba(45, 212, 191, 0.45);
  color: #5eead4;
}

.cal-cell.selected {
  background: rgba(45, 212, 191, 0.2);
  border-color: #2dd4bf;
  color: #f8fafc;
  font-weight: 700;
}

.written-dot {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: #2dd4bf;
  position: absolute;
  bottom: 3px;
}

.cal-quick-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 4px;
}

.count-chip {
  font-size: 11px;
  color: var(--text-secondary);
}

.timeline-divider {
  font-size: 11px;
  color: var(--text-secondary);
  padding-top: 8px;
  border-top: 1px solid var(--border-subtle);
}

.timeline-list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.tl-item {
  padding: 9px 11px;
  border-radius: 9px;
  background: rgba(12, 17, 24, 0.5);
  border: 1px solid var(--border-subtle);
  cursor: pointer;
  transition: all 0.15s ease;
}

.tl-item:hover {
  border-color: rgba(148, 163, 184, 0.3);
}

.tl-item.active {
  border-color: rgba(45, 212, 191, 0.55);
  background: rgba(45, 212, 191, 0.08);
}

.tl-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11px;
}

.tl-date {
  color: #5eead4;
}

.tl-excerpt {
  font-size: 12px;
  color: var(--text-primary);
  margin-top: 3px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tl-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  font-size: 12px;
  color: var(--text-secondary);
  padding: 24px 8px;
  line-height: 1.6;
}

/* 右侧沉浸书页画布 */
.paper-canvas {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 22px 28px;
  background: radial-gradient(circle at top right, rgba(45, 212, 191, 0.05), transparent 42%), var(--bg-surface);
}

.paper-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.date-hero {
  display: flex;
  align-items: center;
  gap: 14px;
}

.big-day {
  font-size: 38px;
  font-weight: 700;
  line-height: 1;
  color: #5eead4;
  letter-spacing: -1px;
}

.ym-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
}

.wk-pill {
  font-size: 12px;
  font-weight: 400;
  color: var(--text-secondary);
}

.sub-quote {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 3px;
}

.paper-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.saved-badge {
  font-size: 11px;
  color: #5eead4;
  padding: 2px 8px;
  border-radius: 999px;
  background: rgba(45, 212, 191, 0.1);
}

/* 4 格战绩徽章条 */
.stats-strip {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
}

.stat-tile {
  padding: 9px 12px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.55);
  border: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.stat-tile.accent {
  border-color: rgba(45, 212, 191, 0.35);
  background: rgba(45, 212, 191, 0.07);
}

.st-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.st-val {
  font-size: 14px;
  font-weight: 600;
  color: #f8fafc;
}

/* 无框沉浸写作区 */
.writing-sheet {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 16px 18px;
  border-radius: 12px;
  background: rgba(11, 16, 23, 0.58);
  border: 1px solid var(--border-subtle);
  transition: border-color 0.2s ease;
}

.writing-sheet:focus-within {
  border-color: rgba(45, 212, 191, 0.42);
}

.seamless-title {
  width: 100%;
  border: none;
  outline: none;
  background: transparent;
  color: #f8fafc;
  font-size: 20px;
  font-weight: 600;
  padding: 2px 0 8px;
  border-bottom: 1px dashed rgba(148, 163, 184, 0.16);
}

.seamless-title::placeholder {
  color: rgba(148, 163, 184, 0.45);
}

.prompt-bar {
  display: flex;
  align-items: center;
  gap: 7px;
  flex-wrap: wrap;
}

.prompt-chip {
  border: 1px solid rgba(148, 163, 184, 0.16);
  background: rgba(148, 163, 184, 0.06);
  color: var(--text-secondary);
  font-size: 11.5px;
  padding: 3px 9px;
  border-radius: 999px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.prompt-chip:hover {
  color: #5eead4;
  border-color: rgba(45, 212, 191, 0.45);
  background: rgba(45, 212, 191, 0.1);
}

.seamless-body {
  flex: 1;
  min-height: 260px;
  width: 100%;
  border: none;
  outline: none;
  resize: none;
  background: transparent;
  color: #e2e8f0;
  font-family: inherit;
  font-size: 15px;
  line-height: 1.9;
  letter-spacing: 0.2px;
}

.seamless-body::placeholder {
  color: rgba(148, 163, 184, 0.42);
}

/* 底部情绪与精力胶囊 */
.paper-footer {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 14px;
  flex-wrap: wrap;
}

.feelings-wrap {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.pill-group {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.pg-label {
  font-size: 12px;
  color: var(--text-secondary);
  margin-right: 2px;
}

.feel-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.5);
  color: var(--text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.feel-pill:hover {
  color: var(--text-primary);
  border-color: rgba(148, 163, 184, 0.35);
}

.feel-pill.active {
  background: rgba(45, 212, 191, 0.18);
  border-color: #2dd4bf;
  color: #f8fafc;
  transform: translateY(-1px);
}

.feel-pill.energy.active {
  background: rgba(245, 158, 11, 0.18);
  border-color: #f59e0b;
}

.save-cluster {
  display: flex;
  align-items: center;
  gap: 12px;
}

.word-counter {
  font-size: 12px;
  color: var(--text-secondary);
}

.wellness-panel {
  border-top: 1px dashed rgba(148, 163, 184, 0.22);
  padding-top: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.wp-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  cursor: pointer;
  font-size: 12.5px;
  color: #cbd5e1;
}

.wp-title {
  display: flex;
  align-items: center;
  gap: 7px;
  font-weight: 600;
  flex-wrap: wrap;
}

.hw-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.12);
  border: 1px solid rgba(45, 212, 191, 0.3);
}

.wp-head-right {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--text-secondary);
}

.wp-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.55);
  border: 1px solid var(--border-subtle);
}

.wp-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.wp-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-secondary);
  min-width: 48px;
}

.wp-controls {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  flex: 1;
}

.slider-box {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.mini-seg {
  display: inline-flex;
  background: rgba(15, 23, 34, 0.8);
  border: 1px solid var(--border-subtle);
  border-radius: 7px;
  overflow: hidden;
}

.mini-seg button {
  border: none;
  background: transparent;
  color: var(--text-secondary);
  font-size: 11px;
  padding: 4px 8px;
  cursor: pointer;
  transition: all 0.14s ease;
}

.mini-seg button.active {
  background: rgba(45, 212, 191, 0.2);
  color: #5eead4;
  font-weight: 600;
}

.mini-seg button.warn-opt.active {
  background: rgba(245, 158, 11, 0.22);
  color: #fbbf24;
}

.tiny-check {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: #cbd5e1;
  cursor: pointer;
}

.tiny-check input {
  accent-color: #2dd4bf;
}

@media (max-width: 960px) {
  .journal-layout {
    grid-template-columns: 1fr;
  }
  .stats-strip {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
