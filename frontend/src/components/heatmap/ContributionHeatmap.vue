<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '@/api'
import { usePhaseStore } from '@/stores/phaseStore'
import type { HeatmapDayCell, HeatmapResponse, HeatmapTheme } from '@/types'

const router = useRouter()
const phaseStore = usePhaseStore()

const data = ref<HeatmapResponse | null>(null)
const selectedSubject = ref<string>('ALL')
const hoveredDay = ref<HeatmapDayCell | null>(null)

const subjectOptions = [
  { label: '综合战力', value: 'ALL' },
  { label: '数学一', value: 'MATH' },
  { label: '408', value: 'CS408' },
  { label: '英语一', value: 'ENGLISH' },
  { label: '预热编程', value: 'PREHEAT' },
  { label: '政治', value: 'POLITICS' }
]

const themeOptions: { label: string; value: HeatmapTheme }[] = [
  { label: '燕园青碧', value: 'JADE' },
  { label: '暗夜琥珀', value: 'AMBER' },
  { label: '经典绿', value: 'GREEN' }
]

const currentTheme = computed(() => phaseStore.current?.settings.heatmapTheme || 'JADE')

async function loadHeatmap() {
  data.value = await api.getHeatmap(selectedSubject.value)
}

async function switchTheme(theme: HeatmapTheme) {
  await phaseStore.updateSettings({ heatmapTheme: theme })
}

// 按周切分 56+ 周矩阵（每列 7 天，周一到周日对齐）
const weeks = computed(() => {
  if (!data.value?.days.length) return []
  const days = data.value.days
  const firstDate = new Date(days[0].date + 'T00:00:00')
  const leadEmpty = (firstDate.getDay() + 6) % 7 // 周一=0 .. 周日=6
  const padded: (HeatmapDayCell | null)[] = [
    ...Array.from({ length: leadEmpty }, () => null),
    ...days
  ]
  const cols: (HeatmapDayCell | null)[][] = []
  for (let i = 0; i < padded.length; i += 7) {
    const slice = padded.slice(i, i + 7)
    while (slice.length < 7) slice.push(null)
    cols.push(slice)
  }
  return cols
})

// 在热力图顶部标注月份和 5 阶段分割标签
const weekMarkers = computed(() => {
  if (!data.value) return []
  const phaseStarts = new Map(data.value.phases.map((p) => [p.startDate.slice(0, 7), p.phaseCode.replace('PHASE_', 'P')]))
  return weeks.value.map((col, idx) => {
    const firstValid = col.find((c) => c !== null)
    if (!firstValid) return { idx, monthLabel: '', phaseLabel: '' }
    const dayNum = Number(firstValid.date.slice(8, 10))
    const ym = firstValid.date.slice(0, 7)
    const showMonth = dayNum <= 7 || idx === 0
    return {
      idx,
      monthLabel: showMonth ? firstValid.date.slice(2, 7).replace('-', '.') : '',
      phaseLabel: showMonth && phaseStarts.has(ym) ? phaseStarts.get(ym)! : ''
    }
  })
})

function openJournal(day: HeatmapDayCell) {
  router.push({ path: '/journal', query: { date: day.date } })
}

function formatSubjects(counts: Record<string, number>) {
  const names: Record<string, string> = {
    MATH: '数一',
    CS408: '408',
    ENGLISH: '英一',
    POLITICS: '政治',
    PREHEAT: '预热'
  }
  return Object.entries(counts)
    .map(([k, v]) => `${names[k] || k}×${v}`)
    .join(' · ')
}

onMounted(loadHeatmap)

defineExpose({ loadHeatmap })
</script>

<template>
  <section class="boya-card heatmap-card" :class="`heatmap-theme-${currentTheme}`">
    <div class="hm-header">
      <div class="hm-title-area">
        <div class="hm-title">13 个月全周期战力热力图</div>
        <div class="hm-stats boya-mono" v-if="data">
          <span>有效活跃 <b>{{ data.activeDays }}</b> 天</span>
          <span>自主输出 <b>{{ data.totalDeepBlocks }}</b> 块</span>
          <span class="muted">听课游离 {{ data.totalPassiveBlocks }} 块</span>
        </div>
      </div>

      <div class="hm-controls">
        <n-radio-group v-model:value="selectedSubject" size="small" @update:value="loadHeatmap">
          <n-radio-button v-for="opt in subjectOptions" :key="opt.value" :value="opt.value">
            {{ opt.label }}
          </n-radio-button>
        </n-radio-group>

        <n-select
          size="small"
          style="width: 108px"
          :value="currentTheme"
          :options="themeOptions"
          @update:value="switchTheme"
        />
      </div>
    </div>

    <div class="hm-scroll">
      <div class="hm-grid-wrap" :style="{ '--week-cols': weeks.length || 57 }">
        <div class="hm-top-axis">
          <div class="day-axis-spacer" />
          <div class="week-markers-grid">
            <div v-for="m in weekMarkers" :key="m.idx" class="week-marker">
              <span v-if="m.phaseLabel" class="phase-pill">{{ m.phaseLabel }}</span>
              <span v-if="m.monthLabel" class="month-text">{{ m.monthLabel }}</span>
            </div>
          </div>
        </div>

        <div class="hm-matrix">
          <div class="day-axis">
            <span>一</span>
            <span />
            <span>三</span>
            <span />
            <span>五</span>
            <span />
            <span>日</span>
          </div>
          <div class="week-cols-grid">
            <div v-for="(col, cIdx) in weeks" :key="cIdx" class="week-col">
              <template v-for="(cell, rIdx) in col" :key="rIdx">
                <div v-if="!cell" class="hm-cell empty-pad" />
                <div
                  v-else
                  class="hm-cell"
                  :class="[
                    `lv-${cell.level}`,
                    { 'is-today': cell.date === data?.today, 'has-journal': cell.hasJournal }
                  ]"
                  @mouseenter="hoveredDay = cell"
                  @click="openJournal(cell)"
                />
              </template>
            </div>
          </div>
        </div>
      </div>
    </div>

    <div class="hm-footer">
      <div class="hover-readout">
        <template v-if="hoveredDay">
          <span class="boya-mono date-tag">{{ hoveredDay.date }}</span>
          <span v-if="hoveredDay.deepBlocks + hoveredDay.passiveBlocks + hoveredDay.fsrsReviewed === 0" class="muted">
            暂无专注或刷卡记录（点击写随笔）
          </span>
          <template v-else>
            <span>自主输出 <b>{{ hoveredDay.deepBlocks }}</b> 块</span>
            <span v-if="Object.keys(hoveredDay.subjectCounts).length">
              [{{ formatSubjects(hoveredDay.subjectCounts) }}]
            </span>
            <span v-if="hoveredDay.fsrsReviewed > 0">
              · FSRS {{ hoveredDay.fsrsReviewed }}张 (留存 {{ Math.round(hoveredDay.recallRate * 100) }}%)
            </span>
            <span v-if="hoveredDay.englishStudySeconds > 0">
              · 背英语 {{ Math.round(hoveredDay.englishStudySeconds / 60) }}m
            </span>
            <span v-if="hoveredDay.journalExcerpt" class="excerpt">· “{{ hoveredDay.journalExcerpt }}”</span>
          </template>
        </template>
        <span v-else class="muted">悬停格子查看当天全科战绩与随笔摘录，点击直达当天随笔（纯听课水时长封顶 Lv.2）</span>
      </div>

      <div class="legend">
        <span>浅</span>
        <i class="hm-cell lv-0" />
        <i class="hm-cell lv-1" />
        <i class="hm-cell lv-2" />
        <i class="hm-cell lv-3" />
        <i class="hm-cell lv-4" />
        <span>高质满格</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.heatmap-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hm-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.hm-title-area {
  display: flex;
  align-items: baseline;
  gap: 14px;
  flex-wrap: wrap;
}

.hm-title {
  font-size: 15px;
  font-weight: 600;
}

.hm-stats {
  display: flex;
  gap: 12px;
  font-size: 12px;
  color: var(--text-secondary);
}

.hm-stats b {
  color: var(--text-primary);
}

.hm-controls {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.hm-scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}

.hm-grid-wrap {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  min-width: 780px;
}

.hm-top-axis {
  display: flex;
  gap: 6px;
  height: 32px;
  align-items: flex-end;
}

.day-axis-spacer {
  width: 18px;
  flex-shrink: 0;
}

.week-markers-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(var(--week-cols), minmax(11px, 1fr));
  gap: 3px;
}

.week-marker {
  height: 30px;
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  font-size: 10px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.phase-pill {
  position: absolute;
  top: 0;
  left: 0;
  font-size: 9px;
  line-height: 14px;
  padding: 0 4px;
  border-radius: 4px;
  background: rgba(45, 212, 191, 0.2);
  color: #5eead4;
  font-weight: 600;
}

.month-text {
  font-size: 10px;
}

.hm-matrix {
  display: flex;
  gap: 6px;
}

.day-axis {
  width: 18px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  font-size: 10px;
  color: var(--text-secondary);
  padding: 1px 0;
}

.week-cols-grid {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(var(--week-cols), minmax(11px, 1fr));
  gap: 3px;
}

.week-col {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.hm-cell {
  width: 100%;
  aspect-ratio: 1 / 1;
  border-radius: 3px;
  cursor: pointer;
  transition: transform 0.12s ease, box-shadow 0.15s ease;
}

.hm-cell:hover:not(.empty-pad) {
  transform: scale(1.22);
  outline: 1px solid rgba(255, 255, 255, 0.5);
}

.empty-pad {
  background: transparent;
  cursor: default;
}

.lv-0 { background: var(--hm-0); }
.lv-1 { background: var(--hm-1); }
.lv-2 { background: var(--hm-2); }
.lv-3 { background: var(--hm-3); }
.lv-4 {
  background: var(--hm-4);
  box-shadow: 0 0 8px var(--hm-glow);
}

.is-today {
  outline: 1.5px solid #f8fafc;
}

.hm-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  color: var(--text-secondary);
  gap: 12px;
  flex-wrap: wrap;
}

.hover-readout {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.date-tag {
  color: #5eead4;
  font-weight: 600;
}

.excerpt {
  color: #cbd5e1;
}

.muted {
  color: var(--text-secondary);
  opacity: 0.78;
}

.legend {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
}

.legend .hm-cell {
  width: 12px;
  height: 12px;
  cursor: default;
}
</style>
