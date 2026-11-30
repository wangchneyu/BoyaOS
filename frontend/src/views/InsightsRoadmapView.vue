<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import { useMessage } from 'naive-ui'
import { Moon, Network, Sparkles, Upload, Watch } from 'lucide-vue-next'
import { api } from '@/api'
import { usePhaseStore } from '@/stores/phaseStore'
import { useAgentStore } from '@/stores/agentStore'
import type { WeeklyInsights, WeeklyWellnessView } from '@/types'

const router = useRouter()
const message = useMessage()
const phaseStore = usePhaseStore()
const agentStore = useAgentStore()

const insights = ref<WeeklyInsights | null>(null)
const wellness = ref<WeeklyWellnessView | null>(null)
const importingHuawei = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)

const subjectChartRef = ref<HTMLElement | null>(null)
const trendChartRef = ref<HTMLElement | null>(null)
const wellnessChartRef = ref<HTMLElement | null>(null)
let chartA: echarts.ECharts | null = null
let chartB: echarts.ECharts | null = null
let chartC: echarts.ECharts | null = null

const subjectNames: Record<string, string> = {
  MATH: '数学一',
  CS408: '408',
  ENGLISH: '英语一',
  PREHEAT: '预热/编程',
  POLITICS: '政治'
}

async function loadAll() {
  const [ins, well] = await Promise.all([api.getWeeklyInsights(), api.getWeeklyWellness()])
  insights.value = ins
  wellness.value = well
  agentStore.setPageFocus(
    'WEEKLY',
    { insights: ins, wellness: well },
    '周度科研体检、睡眠效率与五阶段路线'
  )
  await nextTick()
  renderCharts()
}

function triggerHuaweiUpload() {
  fileInputRef.value?.click()
}

async function handleHuaweiFileChange(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  importingHuawei.value = true
  try {
    const res = await api.importHuaweiSleep(file)
    message.success(res.message)
    await loadAll()
  } catch (err) {
    message.error((err as Error).message)
  } finally {
    importingHuawei.value = false
    input.value = ''
  }
}

function renderCharts() {
  if (insights.value && subjectChartRef.value) {
    chartA?.dispose()
    chartA = echarts.init(subjectChartRef.value)
    const entries = Object.entries(insights.value.subjectMinutes)
    chartA.setOption({
      backgroundColor: 'transparent',
      tooltip: { trigger: 'item' },
      series: [
        {
          type: 'pie',
          radius: ['45%', '72%'],
          label: { color: '#cbd5e1', formatter: entries.length ? '{b}: {c}m' : '{b}' },
          data: entries.length
            ? entries.map(([k, v]) => ({ name: subjectNames[k] || k, value: v }))
            : [{ name: '本周暂无专注块', value: 1, itemStyle: { color: '#1e293b' } }]
        }
      ]
    })
  }
  if (insights.value && trendChartRef.value) {
    chartB?.dispose()
    chartB = echarts.init(trendChartRef.value)
    const trend = insights.value.dailyTrend
    chartB.setOption({
      backgroundColor: 'transparent',
      tooltip: { trigger: 'axis' },
      legend: { data: ['自主输出块', 'FSRS留存%', '精力分'], textStyle: { color: '#94a3b8' } },
      xAxis: {
        type: 'category',
        data: trend.map((d) => d.date.slice(5)),
        axisLabel: { color: '#94a3b8' }
      },
      yAxis: [
        { type: 'value', name: '块/分', axisLabel: { color: '#94a3b8' }, splitLine: { lineStyle: { color: '#1e293b' } } },
        { type: 'value', name: '%', max: 100, axisLabel: { color: '#94a3b8' }, splitLine: { show: false } }
      ],
      series: [
        { name: '自主输出块', type: 'bar', data: trend.map((d) => d.deepBlocks), itemStyle: { color: '#2dd4bf' } },
        { name: '精力分', type: 'line', data: trend.map((d) => d.energyScore ?? 0), itemStyle: { color: '#f59e0b' } },
        {
          name: 'FSRS留存%',
          type: 'line',
          yAxisIndex: 1,
          data: trend.map((d) => Math.round(d.recallRate * 100)),
          itemStyle: { color: '#38bdf8' }
        }
      ]
    })
  }
  if (wellness.value && wellnessChartRef.value) {
    chartC?.dispose()
    chartC = echarts.init(wellnessChartRef.value)
    const days = wellness.value.days
    chartC.setOption({
      backgroundColor: 'transparent',
      tooltip: { trigger: 'axis' },
      legend: { data: ['睡眠时长(h)', '自主输出块', '华为睡眠分'], textStyle: { color: '#94a3b8' } },
      xAxis: {
        type: 'category',
        data: days.map((d) => d.date.slice(5)),
        axisLabel: { color: '#94a3b8' }
      },
      yAxis: [
        { type: 'value', name: '小时/块', min: 0, max: 11, axisLabel: { color: '#94a3b8' }, splitLine: { lineStyle: { color: '#1e293b' } } },
        { type: 'value', name: '睡眠分', min: 0, max: 100, axisLabel: { color: '#94a3b8' }, splitLine: { show: false } }
      ],
      series: [
        {
          name: '睡眠时长(h)',
          type: 'line',
          smooth: true,
          connectNulls: true,
          data: days.map((d) => d.sleepHours ?? null),
          itemStyle: { color: '#a78bfa' },
          areaStyle: { color: 'rgba(167, 139, 250, 0.14)' }
        },
        {
          name: '自主输出块',
          type: 'bar',
          barMaxWidth: 22,
          data: days.map((d) => d.deepBlocks),
          itemStyle: { color: '#2dd4bf' }
        },
        {
          name: '华为睡眠分',
          type: 'line',
          yAxisIndex: 1,
          smooth: true,
          connectNulls: true,
          data: days.map((d) => d.sleepScore ?? null),
          itemStyle: { color: '#f59e0b' }
        }
      ]
    })
  }
}

onMounted(loadAll)
onUnmounted(() => {
  chartA?.dispose()
  chartB?.dispose()
  chartC?.dispose()
})
</script>

<template>
  <div class="insights-page">
    <!-- 周度科研体检区 -->
    <div class="boya-card">
      <div class="sec-head">
        <div>
          <div class="sec-title">周度科研体检卡（近 7 天真实表现）</div>
          <div class="sec-sub" v-if="insights">
            自主输出 {{ insights.deepBlocks }} 块 · 听课游离 {{ insights.passiveBlocks }} 块 ·
            FSRS 累计 {{ insights.totalFsrsReviews }} 次（真实提取通过率 {{ Math.round(insights.weeklyRecallRate * 100) }}%）
          </div>
        </div>
        <div style="display: flex; gap: 8px; flex-wrap: wrap">
          <n-button size="small" secondary @click="router.push('/graph')">
            <template #icon><Network :size="14" /></template>
            打开 408 知识图谱
          </n-button>
          <n-button
            size="small"
            type="primary"
            secondary
            @click="agentStore.openWithFocus('WEEKLY', { insights, wellness } as any, '本周科研与身心体检诊断')"
          >
            <template #icon><Sparkles :size="14" /></template>
            让 BoyaAgent 诊断本周
          </n-button>
        </div>
      </div>

      <div class="charts-grid">
        <div ref="subjectChartRef" class="chart-box" />
        <div ref="trendChartRef" class="chart-box" />
      </div>
    </div>

    <!-- V2 周日身心与睡眠效率体检（华为手表方案二联动） -->
    <div class="boya-card wellness-card">
      <div class="sec-head">
        <div>
          <div class="sec-title" style="display: flex; align-items: center; gap: 8px">
            <Moon :size="16" color="#a78bfa" />
            <span>周日身心与睡眠效率体检（华为手表联动）</span>
          </div>
          <div class="sec-sub" v-if="wellness">
            日均睡眠 <b style="color: #e2e8f0">{{ wellness.avgSleepHours != null ? wellness.avgSleepHours + 'h' : '未记录' }}</b> ·
            华为睡眠均分 <b style="color: #fbbf24">{{ wellness.avgSleepScore ?? '—' }}</b> ·
            华为精修 {{ wellness.huaweiImportedDays }} 天 ·
            午餐晕碳 {{ wellness.carbCrashDays }} 天 ·
            14点后咖啡因 {{ wellness.lateCaffeineDays }} 天
          </div>
        </div>

        <div style="display: flex; align-items: center; gap: 8px">
          <input
            ref="fileInputRef"
            type="file"
            accept=".zip,.json"
            style="display: none"
            @change="handleHuaweiFileChange"
          />
          <n-button size="small" type="primary" :loading="importingHuawei" @click="triggerHuaweiUpload">
            <template #icon><Upload :size="14" /></template>
            导入华为运动健康 ZIP / JSON
          </n-button>
        </div>
      </div>

      <div class="wellness-grid">
        <div ref="wellnessChartRef" class="chart-box" />
        <div class="diag-panel" v-if="wellness">
          <div class="diag-head">
            <Watch :size="14" color="#5eead4" />
            <span>自动生理-效率关联结论</span>
          </div>
          <ul class="diag-list">
            <li v-for="(line, idx) in wellness.insights" :key="idx">{{ line }}</li>
          </ul>
          <div class="diag-tip">
            平时周一至周六在「放空随笔」底部 3 秒微录；周日导一次华为隐私中心健康包（ZIP 或睡眠 JSON）拖入上方按钮，即可自动覆盖精修深睡与静息心率。
          </div>
        </div>
      </div>
    </div>

    <!-- 五阶段全景时间轴（支持预览） -->
    <div class="boya-card">
      <div class="sec-head">
        <div class="sec-title">28 考研北大计院（081200 · 11408）五阶段全景路线</div>
        <n-button v-if="phaseStore.isPreviewing" size="tiny" type="warning" @click="phaseStore.setPreview(null)">
          退出未来预览，回到当前阶段
        </n-button>
      </div>

      <div class="phase-grid">
        <div
          v-for="p in phaseStore.phases"
          :key="p.phaseCode"
          class="phase-card"
          :class="{ current: p.phaseCode === phaseStore.current?.activePhase.phaseCode }"
        >
          <div class="pc-top">
            <span class="boya-mono pc-code">{{ p.phaseCode }}</span>
            <n-tag v-if="p.phaseCode === phaseStore.current?.activePhase.phaseCode" size="tiny" type="success">当前</n-tag>
          </div>
          <div class="pc-name">{{ p.phaseName }}</div>
          <div class="pc-dates boya-mono">{{ p.startDate }} ~ {{ p.endDate }}</div>
          <p class="pc-desc">{{ p.description }}</p>
          <div class="pc-meta boya-mono">
            {{ p.focusMinutes }}+{{ p.breakMinutes }}m · 留存目标 {{ Math.round(p.targetRetention * 100) }}%
          </div>
          <div class="pc-actions">
            <n-button size="tiny" secondary @click="phaseStore.setPreview(p.phaseCode)">预览此阶段课表</n-button>
            <n-button size="tiny" quaternary type="primary" @click="phaseStore.overridePhase(p.phaseCode)">切至此阶段</n-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.insights-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.sec-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
  flex-wrap: wrap;
  gap: 8px;
}

.sec-title {
  font-size: 15px;
  font-weight: 600;
}

.sec-sub {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.charts-grid {
  display: grid;
  grid-template-columns: 0.85fr 1.15fr;
  gap: 14px;
}

.wellness-grid {
  display: grid;
  grid-template-columns: 1.35fr 0.85fr;
  gap: 16px;
  align-items: stretch;
}

.chart-box {
  height: 250px;
}

.diag-panel {
  padding: 14px 16px;
  border-radius: 10px;
  background: rgba(12, 17, 24, 0.55);
  border: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.diag-head {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  font-weight: 600;
  color: #5eead4;
}

.diag-list {
  margin: 0;
  padding-left: 18px;
  display: flex;
  flex-direction: column;
  gap: 7px;
  font-size: 12.5px;
  color: #e2e8f0;
  line-height: 1.55;
  flex: 1;
}

.diag-tip {
  font-size: 11.5px;
  color: var(--text-secondary);
  line-height: 1.5;
  padding-top: 8px;
  border-top: 1px dashed var(--border-subtle);
}

.phase-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(210px, 1fr));
  gap: 12px;
}

.phase-card {
  padding: 14px;
  border-radius: 10px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.55);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.phase-card.current {
  border-color: rgba(45, 212, 191, 0.55);
  background: rgba(45, 212, 191, 0.08);
}

.pc-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.pc-code {
  font-size: 11px;
  color: #5eead4;
}

.pc-name {
  font-size: 15px;
  font-weight: 600;
}

.pc-dates,
.pc-meta {
  font-size: 11px;
  color: var(--text-secondary);
}

.pc-desc {
  font-size: 12px;
  color: #cbd5e1;
  margin: 2px 0 4px;
  line-height: 1.5;
  flex: 1;
}

.pc-actions {
  display: flex;
  gap: 6px;
  margin-top: 4px;
}

@media (max-width: 960px) {
  .charts-grid,
  .wellness-grid {
    grid-template-columns: 1fr;
  }
}
</style>
