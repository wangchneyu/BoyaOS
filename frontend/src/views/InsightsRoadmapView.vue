<script setup lang="ts">
import { nextTick, onMounted, onUnmounted, ref } from 'vue'
import * as echarts from 'echarts'
import { Lock, Sparkles } from 'lucide-vue-next'
import { api } from '@/api'
import { usePhaseStore } from '@/stores/phaseStore'
import { useAgentStore } from '@/stores/agentStore'
import type { WeeklyInsights } from '@/types'

const phaseStore = usePhaseStore()
const agentStore = useAgentStore()

const insights = ref<WeeklyInsights | null>(null)
const subjectChartRef = ref<HTMLElement | null>(null)
const trendChartRef = ref<HTMLElement | null>(null)
let chartA: echarts.ECharts | null = null
let chartB: echarts.ECharts | null = null

const subjectNames: Record<string, string> = {
  MATH: '数学一',
  CS408: '408',
  ENGLISH: '英语一',
  PREHEAT: '预热/编程',
  POLITICS: '政治'
}

async function loadInsights() {
  insights.value = await api.getWeeklyInsights()
  agentStore.setPageFocus('WEEKLY', insights.value as unknown as Record<string, unknown>, '周度科研体检与五阶段路线')
  await nextTick()
  renderCharts()
}

function renderCharts() {
  if (!insights.value) return
  if (subjectChartRef.value) {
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
  if (trendChartRef.value) {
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
}

onMounted(loadInsights)
onUnmounted(() => {
  chartA?.dispose()
  chartB?.dispose()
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
        <n-button
          size="small"
          type="primary"
          secondary
          @click="agentStore.openWithFocus('WEEKLY', insights as any, '本周科研体检诊断')"
        >
          <template #icon><Sparkles :size="14" /></template>
          让 BoyaAgent 诊断本周
        </n-button>
      </div>

      <div class="charts-grid">
        <div ref="subjectChartRef" class="chart-box" />
        <div ref="trendChartRef" class="chart-box" />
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

    <!-- V2 408 Obsidian 知识图谱槽位预告 -->
    <div class="boya-card v2-slot">
      <div class="v2-head">
        <Lock :size="16" color="#94a3b8" />
        <span>V2 扩展预留：408 王道 Obsidian 知识图谱 & 每日饮食分析（2027.02 Phase 1 起解锁）</span>
      </div>
      <p class="v2-desc">
        数据库 `knowledge_node`、`knowledge_edge` 与 Agent 上下文接口 `GET /api/agent/study-context` 已就绪：
        未来将直接预置标准王道 408 考纲图谱骨架（免手建，点选状态即可），供 BoyaAgent 在学习操作系统/计网时主动关联数据结构与计组做滚动复习，且严格保证超前提问绝不拒答。
      </p>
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

.chart-box {
  height: 250px;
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

.v2-slot {
  border-style: dashed;
  opacity: 0.9;
}

.v2-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
}

.v2-desc {
  margin: 8px 0 0;
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.65;
}

@media (max-width: 960px) {
  .charts-grid {
    grid-template-columns: 1fr;
  }
}
</style>
