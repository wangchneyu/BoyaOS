<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts'
import { NButton, NTag } from 'naive-ui'
import { Activity, ArrowRight, Check, Moon, Network, Sparkles } from 'lucide-vue-next'
import { api } from '@/api'
import { usePhaseStore } from '@/stores/phaseStore'
import { useAgentStore } from '@/stores/agentStore'
import type { WeeklyInsights, WeeklyWellnessView } from '@/types'

const router = useRouter()
const phaseStore = usePhaseStore()
const agentStore = useAgentStore()

const insights = ref<WeeklyInsights | null>(null)
const wellness = ref<WeeklyWellnessView | null>(null)

const subjectChartRef = ref<HTMLElement | null>(null)
const trendChartRef = ref<HTMLElement | null>(null)
let chartA: echarts.ECharts | null = null
let chartB: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

const subjectMeta: Record<string, { label: string; color: string }> = {
  CS408: { label: '408 专业课', color: '#2dd4bf' },
  MATH: { label: '数学一', color: '#38bdf8' },
  ENGLISH: { label: '英语一', color: '#a78bfa' },
  PREHEAT: { label: '预热 / 编程', color: '#f59e0b' },
  POLITICS: { label: '政治', color: '#fb7185' }
}

const subjectEntries = computed(() => {
  const map = insights.value?.subjectMinutes || {}
  return Object.entries(map)
    .filter(([, mins]) => mins > 0)
    .map(([key, mins]) => ({
      key,
      label: subjectMeta[key]?.label || key,
      color: subjectMeta[key]?.color || '#94a3b8',
      minutes: mins
    }))
    .sort((a, b) => b.minutes - a.minutes)
})

const totalMinutes = computed(() => subjectEntries.value.reduce((acc, item) => acc + item.minutes, 0))

const totalHoursText = computed(() => {
  const mins = totalMinutes.value
  if (!mins) return '0.0h'
  return `${(mins / 60).toFixed(1)}h`
})

const topSubjectText = computed(() => {
  const first = subjectEntries.value[0]
  return first ? `重心：${first.label} (${first.minutes}m)` : '本周暂无专注记录'
})

const deepRatioPct = computed(() => {
  const deep = insights.value?.deepBlocks ?? 0
  const passive = insights.value?.passiveBlocks ?? 0
  const total = deep + passive
  return total ? Math.round((deep / total) * 100) : 0
})

const activePhase = computed(() => phaseStore.current?.activePhase || null)

const activePhaseIndex = computed(() => {
  const code = activePhase.value?.phaseCode
  if (!code) return -1
  return phaseStore.phases.findIndex((p) => p.phaseCode === code)
})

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

function renderCharts() {
  if (insights.value && subjectChartRef.value) {
    if (!chartA) {
      chartA = echarts.init(subjectChartRef.value)
    }
    if (subjectEntries.value.length > 0) {
      chartA.setOption(
        {
          backgroundColor: 'transparent',
          tooltip: {
            trigger: 'item',
            backgroundColor: '#0b1220',
            borderColor: 'rgba(148, 163, 184, 0.24)',
            textStyle: { color: '#e2e8f0', fontSize: 12 },
            formatter: '{b}: {c}m ({d}%)'
          },
          series: [
            {
              type: 'pie',
              radius: ['58%', '82%'],
              center: ['50%', '50%'],
              itemStyle: { borderColor: '#0c1320', borderWidth: 2, borderRadius: 4 },
              label: { show: false },
              data: subjectEntries.value.map((e) => ({
                name: e.label,
                value: e.minutes,
                itemStyle: { color: e.color }
              }))
            }
          ]
        },
        true
      )
    } else {
      chartA.clear()
    }
  }

  if (insights.value && trendChartRef.value) {
    if (!chartB) {
      chartB = echarts.init(trendChartRef.value)
    }
    const trend = insights.value.dailyTrend
    chartB.setOption(
      {
        backgroundColor: 'transparent',
        tooltip: {
          trigger: 'axis',
          backgroundColor: '#0b1220',
          borderColor: 'rgba(148, 163, 184, 0.24)',
          textStyle: { color: '#e2e8f0', fontSize: 12 }
        },
        legend: {
          top: 0,
          data: ['自主输出块', 'FSRS留存%', '精力分'],
          textStyle: { color: '#94a3b8', fontSize: 11 }
        },
        grid: { top: 32, right: 38, bottom: 24, left: 34 },
        xAxis: {
          type: 'category',
          data: trend.map((d) => d.date.slice(5)),
          axisLabel: { color: '#94a3b8', fontSize: 11 },
          axisLine: { lineStyle: { color: 'rgba(148, 163, 184, 0.18)' } }
        },
        yAxis: [
          {
            type: 'value',
            name: '块/分',
            nameTextStyle: { color: '#64748b', fontSize: 10 },
            axisLabel: { color: '#64748b', fontSize: 10 },
            splitLine: { lineStyle: { color: 'rgba(148, 163, 184, 0.08)' } }
          },
          {
            type: 'value',
            name: '%',
            min: 0,
            max: 100,
            nameTextStyle: { color: '#64748b', fontSize: 10 },
            axisLabel: { color: '#64748b', fontSize: 10 },
            splitLine: { show: false }
          }
        ],
        series: [
          {
            name: '自主输出块',
            type: 'bar',
            barMaxWidth: 18,
            itemStyle: {
              borderRadius: [5, 5, 0, 0],
              color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                { offset: 0, color: 'rgba(45, 212, 191, 0.92)' },
                { offset: 1, color: 'rgba(45, 212, 191, 0.24)' }
              ])
            },
            data: trend.map((d) => d.deepBlocks)
          },
          {
            name: '精力分',
            type: 'line',
            smooth: true,
            symbolSize: 6,
            itemStyle: { color: '#f59e0b' },
            lineStyle: { width: 2, color: '#f59e0b' },
            data: trend.map((d) => d.energyScore ?? null)
          },
          {
            name: 'FSRS留存%',
            type: 'line',
            yAxisIndex: 1,
            smooth: true,
            symbolSize: 6,
            itemStyle: { color: '#38bdf8' },
            lineStyle: { width: 2, type: 'dashed', color: '#38bdf8' },
            data: trend.map((d) => Math.round(d.recallRate * 100))
          }
        ]
      },
      true
    )
  }
}

onMounted(() => {
  void loadAll()
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      chartA?.resize()
      chartB?.resize()
    })
    if (subjectChartRef.value) resizeObserver.observe(subjectChartRef.value)
    if (trendChartRef.value) resizeObserver.observe(trendChartRef.value)
  }
})

onUnmounted(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  chartA?.dispose()
  chartB?.dispose()
  chartA = null
  chartB = null
})
</script>

<template>
  <div class="insights-page">
    <!-- 极简顶栏 -->
    <header class="ir-header">
      <div class="ir-head-left">
        <h2 class="ir-title">周度体检与 11408 路线</h2>
        <span v-if="activePhase" class="boya-mono phase-pill">
          {{ activePhase.phaseName }}
        </span>
        <n-button v-if="phaseStore.isPreviewing" size="tiny" type="warning" secondary @click="phaseStore.setPreview(null)">
          退出预览 · 回到当前阶段
        </n-button>
      </div>
      <div class="ir-head-actions">
        <n-button size="small" secondary @click="router.push('/wellness')">
          <template #icon><Moon :size="14" /></template>
          睡眠与饮食
        </n-button>
        <n-button size="small" secondary @click="router.push('/graph')">
          <template #icon><Network :size="14" /></template>
          408 知识图谱
        </n-button>
        <n-button
          size="small"
          type="primary"
          secondary
          @click="agentStore.openWithFocus('WEEKLY', { insights, wellness } as any, '本周科研与身心体检诊断')"
        >
          <template #icon><Sparkles :size="14" /></template>
          AI 周度诊断
        </n-button>
      </div>
    </header>

    <!-- 4 列核心体检 KPI（无套娃卡片，仅细分割线） -->
    <section class="boya-card kpi-strip">
      <div class="kpi-cell">
        <div class="kc-label">本周专注总计</div>
        <div class="kc-value boya-mono">{{ totalHoursText }}</div>
        <div class="kc-sub">{{ topSubjectText }}</div>
      </div>

      <div class="kpi-cell">
        <div class="kc-label">自主输出块</div>
        <div class="kc-value boya-mono" style="color: #5eead4">
          {{ insights?.deepBlocks ?? 0 }} <span class="kc-unit">块</span>
        </div>
        <div class="kc-sub">
          听课游离 {{ insights?.passiveBlocks ?? 0 }} 块 · 主动占比 {{ deepRatioPct }}%
        </div>
      </div>

      <div class="kpi-cell">
        <div class="kc-label">FSRS 真实留存</div>
        <div class="kc-value boya-mono" style="color: #7dd3fc">
          {{ Math.round((insights?.weeklyRecallRate ?? 0) * 100) }}<span class="kc-unit">%</span>
        </div>
        <div class="kc-sub">
          近 7 天 {{ insights?.totalFsrsReviews ?? 0 }} 次提取 · 目标 {{ Math.round((activePhase?.targetRetention ?? 0.9) * 100) }}%
        </div>
      </div>

      <button type="button" class="kpi-cell clickable" @click="router.push('/wellness')">
        <div class="kc-label">
          7 日睡眠均线
          <ArrowRight :size="12" style="margin-left: auto; opacity: 0.7" />
        </div>
        <div class="kc-value boya-mono" style="color: #a78bfa">
          {{ wellness?.avgSleepHours != null ? `${wellness.avgSleepHours}h` : '--' }}
          <span v-if="wellness?.avgSleepScore" class="kc-unit">· {{ wellness.avgSleepScore }}分</span>
        </div>
        <div class="kc-sub">
          晕碳 {{ wellness?.carbCrashDays ?? 0 }} 天 · 14点后咖啡 {{ wellness?.lateCaffeineDays ?? 0 }} 天
        </div>
      </button>
    </section>

    <!-- 双栏图表区 -->
    <section class="charts-row">
      <!-- 学科时间环形图 -->
      <div class="boya-card chart-card">
        <div class="cc-head">
          <span class="cc-title">学科投入分布</span>
          <span class="boya-mono cc-meta">{{ totalMinutes }} 分钟</span>
        </div>

        <div class="donut-layout">
          <div class="donut-box">
            <div ref="subjectChartRef" class="donut-canvas" />
            <div class="donut-center">
              <div class="dc-num boya-mono">{{ totalHoursText }}</div>
              <div class="dc-lbl">{{ subjectEntries.length ? '总投入' : '待启动' }}</div>
            </div>
          </div>

          <div v-if="subjectEntries.length" class="subject-legend">
            <div v-for="item in subjectEntries" :key="item.key" class="sl-row">
              <span class="sl-dot" :style="{ background: item.color }" />
              <span class="sl-name">{{ item.label }}</span>
              <span class="sl-val boya-mono">{{ item.minutes }}m</span>
              <span class="sl-pct boya-mono">{{ Math.round((item.minutes / Math.max(1, totalMinutes)) * 100) }}%</span>
            </div>
          </div>
          <div v-else class="empty-legend">
            本周尚无已完成的专注块，前往「专注沉浸室」开启首个计时块即可生成分布。
          </div>
        </div>
      </div>

      <!-- 7日趋势双轴图 -->
      <div class="boya-card chart-card">
        <div class="cc-head">
          <span class="cc-title">近 7 日自主输出 × 留存 × 精力曲线</span>
          <span class="cc-meta">反映真实脑力产出效率</span>
        </div>
        <div ref="trendChartRef" class="trend-canvas" />
        <div v-if="wellness?.insights?.length" class="trend-footnote">
          <Activity :size="13" color="#2dd4bf" style="flex-shrink: 0" />
          <span>{{ wellness.insights[0] }}</span>
        </div>
      </div>
    </section>

    <!-- 五阶段全景时间轴 -->
    <section class="boya-card roadmap-card">
      <div class="cc-head">
        <div>
          <span class="cc-title">28 考研北大计院（081200 · 11408）五阶段全景路线</span>
          <span class="cc-meta" style="margin-left: 10px">点击任意阶段可预览其每日配额与推荐课表</span>
        </div>
      </div>

      <!-- 进度轨道 -->
      <div v-if="phaseStore.phases.length" class="timeline-rail">
        <div
          v-for="(p, idx) in phaseStore.phases"
          :key="p.phaseCode + '-rail'"
          class="tr-step"
          :class="{
            done: activePhaseIndex > idx,
            current: p.phaseCode === activePhase?.phaseCode,
            previewing: p.phaseCode === phaseStore.previewPhaseCode && p.phaseCode !== activePhase?.phaseCode
          }"
        >
          <span class="tr-node">
            <Check v-if="activePhaseIndex > idx" :size="11" />
            <span v-else class="boya-mono">{{ idx + 1 }}</span>
          </span>
          <span class="tr-name">{{ p.phaseName }}</span>
          <span v-if="idx < phaseStore.phases.length - 1" class="tr-line" />
        </div>
      </div>

      <!-- 五阶段卡片 -->
      <div class="phase-grid">
        <div
          v-for="(p, idx) in phaseStore.phases"
          :key="p.phaseCode"
          class="phase-card"
          :class="{
            current: p.phaseCode === activePhase?.phaseCode,
            previewing: p.phaseCode === phaseStore.previewPhaseCode && p.phaseCode !== activePhase?.phaseCode,
            done: activePhaseIndex > idx
          }"
        >
          <div class="pc-top">
            <span class="boya-mono pc-code">{{ p.phaseCode }}</span>
            <n-tag v-if="p.phaseCode === activePhase?.phaseCode" size="tiny" :bordered="false" type="success">
              当前阶段
            </n-tag>
            <n-tag
              v-else-if="p.phaseCode === phaseStore.previewPhaseCode"
              size="tiny"
              :bordered="false"
              type="warning"
            >
              预览中
            </n-tag>
            <span v-else-if="activePhaseIndex > idx" class="boya-mono pc-done-lbl">已完成</span>
          </div>

          <div class="pc-name">{{ p.phaseName }}</div>
          <div class="pc-dates boya-mono">{{ p.startDate }} ~ {{ p.endDate }}</div>
          <p class="pc-desc">{{ p.description }}</p>

          <div class="pc-meta boya-mono">
            {{ p.focusMinutes }}+{{ p.breakMinutes }}m · 留存 {{ Math.round(p.targetRetention * 100) }}%
          </div>

          <div class="pc-actions">
            <n-button
              size="tiny"
              :type="p.phaseCode === phaseStore.previewPhaseCode ? 'warning' : 'default'"
              secondary
              @click="phaseStore.setPreview(p.phaseCode === phaseStore.previewPhaseCode ? null : p.phaseCode)"
            >
              {{ p.phaseCode === phaseStore.previewPhaseCode ? '取消预览' : '预览课表' }}
            </n-button>
            <n-button
              v-if="p.phaseCode !== activePhase?.phaseCode"
              size="tiny"
              quaternary
              type="primary"
              @click="phaseStore.overridePhase(p.phaseCode)"
            >
              切至此阶段
            </n-button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.insights-page {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.ir-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.ir-head-left,
.ir-head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.ir-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #f8fafc;
}

.phase-pill {
  font-size: 11.5px;
  padding: 2px 10px;
  border-radius: 999px;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.12);
  border: 1px solid rgba(45, 212, 191, 0.25);
}

/* 4 列 KPI 条 */
.kpi-strip {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  padding: 0;
  overflow: hidden;
  background:
    radial-gradient(circle at top left, rgba(45, 212, 191, 0.06), transparent 45%),
    var(--bg-card);
}

.kpi-cell {
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  border-right: 1px solid rgba(148, 163, 184, 0.1);
  background: transparent;
  border-top: none;
  border-bottom: none;
  border-left: none;
  text-align: left;
}

.kpi-cell:last-child {
  border-right: none;
}

.kpi-cell.clickable {
  cursor: pointer;
  transition: background 0.15s ease;
}

.kpi-cell.clickable:hover {
  background: rgba(167, 139, 250, 0.07);
}

.kc-label {
  display: flex;
  align-items: center;
  font-size: 12px;
  color: var(--text-secondary);
}

.kc-value {
  font-size: 26px;
  font-weight: 700;
  line-height: 1.15;
  color: #f8fafc;
}

.kc-unit {
  font-size: 12.5px;
  font-weight: 500;
  color: var(--text-secondary);
}

.kc-sub {
  font-size: 11.5px;
  color: var(--text-secondary);
}

/* 双栏图表区 */
.charts-row {
  display: grid;
  grid-template-columns: 0.85fr 1.15fr;
  gap: 14px;
}

.chart-card {
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.cc-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.cc-title {
  font-size: 14.5px;
  font-weight: 600;
  color: #f8fafc;
}

.cc-meta {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.donut-layout {
  display: flex;
  align-items: center;
  gap: 20px;
  min-height: 225px;
}

.donut-box {
  position: relative;
  width: 190px;
  height: 190px;
  flex-shrink: 0;
}

.donut-canvas {
  width: 100%;
  height: 100%;
}

.donut-center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

.dc-num {
  font-size: 20px;
  font-weight: 700;
  color: #f8fafc;
}

.dc-lbl {
  font-size: 11px;
  color: var(--text-secondary);
}

.subject-legend {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.sl-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
}

.sl-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex-shrink: 0;
}

.sl-name {
  flex: 1;
  color: #e2e8f0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sl-val {
  color: #94a3b8;
  font-size: 12px;
}

.sl-pct {
  width: 34px;
  text-align: right;
  color: #5eead4;
  font-size: 12px;
}

.empty-legend {
  flex: 1;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--text-secondary);
}

.trend-canvas {
  width: 100%;
  height: 210px;
}

.trend-footnote {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12px;
  color: #94a3b8;
  padding-top: 8px;
  border-top: 1px solid rgba(148, 163, 184, 0.1);
}

/* 五阶段时间轴 */
.roadmap-card {
  padding: 18px 20px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.timeline-rail {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
  padding: 4px 2px;
}

.tr-step {
  position: relative;
  display: flex;
  align-items: center;
  gap: 8px;
}

.tr-node {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 600;
  flex-shrink: 0;
  border: 1.5px solid rgba(148, 163, 184, 0.35);
  background: rgba(15, 23, 42, 0.85);
  color: #94a3b8;
  z-index: 1;
}

.tr-step.done .tr-node {
  border-color: rgba(45, 212, 191, 0.55);
  background: rgba(45, 212, 191, 0.14);
  color: #5eead4;
}

.tr-step.current .tr-node {
  border-color: #2dd4bf;
  background: #2dd4bf;
  color: #06131a;
  box-shadow: 0 0 12px rgba(45, 212, 191, 0.45);
}

.tr-step.previewing .tr-node {
  border-color: #f59e0b;
  color: #fbbf24;
}

.tr-name {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.tr-step.current .tr-name {
  color: #f8fafc;
  font-weight: 600;
}

.tr-line {
  flex: 1;
  height: 1px;
  background: rgba(148, 163, 184, 0.2);
}

.tr-step.done .tr-line {
  background: rgba(45, 212, 191, 0.45);
}

.phase-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}

.phase-card {
  padding: 14px;
  border-radius: 12px;
  border: 1px solid rgba(148, 163, 184, 0.14);
  background: rgba(10, 15, 25, 0.52);
  display: flex;
  flex-direction: column;
  gap: 6px;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.phase-card.done {
  opacity: 0.78;
}

.phase-card.current {
  border-color: rgba(45, 212, 191, 0.55);
  background: radial-gradient(circle at top left, rgba(45, 212, 191, 0.12), transparent 65%), rgba(10, 15, 25, 0.72);
}

.phase-card.previewing {
  border-color: rgba(245, 158, 11, 0.55);
  background: rgba(245, 158, 11, 0.06);
}

.pc-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  min-height: 20px;
}

.pc-code {
  font-size: 11px;
  color: #5eead4;
}

.pc-done-lbl {
  font-size: 10.5px;
  color: var(--text-secondary);
}

.pc-name {
  font-size: 14.5px;
  font-weight: 600;
  color: #f8fafc;
}

.pc-dates,
.pc-meta {
  font-size: 11px;
  color: var(--text-secondary);
}

.pc-desc {
  font-size: 12px;
  color: #94a3b8;
  margin: 2px 0 4px;
  line-height: 1.5;
  flex: 1;
}

.pc-actions {
  display: flex;
  gap: 6px;
  margin-top: 4px;
}

@media (max-width: 1220px) {
  .kpi-strip {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .kpi-cell {
    border-bottom: 1px solid rgba(148, 163, 184, 0.1);
  }

  .timeline-rail {
    display: none;
  }

  .phase-grid {
    grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  }
}

@media (max-width: 960px) {
  .charts-row {
    grid-template-columns: 1fr;
  }

  .donut-layout {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
