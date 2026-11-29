<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { darkTheme, NConfigProvider, NDialogProvider, NMessageProvider } from 'naive-ui'
import {
  Activity,
  BookOpen,
  CalendarClock,
  Clock,
  Download,
  Flame,
  NotebookPen,
  SlidersHorizontal,
  Sparkles,
  SplitSquareVertical,
  Timer
} from 'lucide-vue-next'
import { usePhaseStore } from '@/stores/phaseStore'
import { useTimerStore } from '@/stores/timerStore'
import { useAgentStore } from '@/stores/agentStore'
import { useHotkeys } from '@/composables/useHotkeys'
import { api } from '@/api'
import AgentDrawer from '@/components/agent/AgentDrawer.vue'
import PhaseEditorModal from '@/components/settings/PhaseEditorModal.vue'
import ZenFocusOverlay from '@/components/timer/ZenFocusOverlay.vue'

const route = useRoute()
const router = useRouter()
const phaseStore = usePhaseStore()
const timerStore = useTimerStore()
const agentStore = useAgentStore()

const showSettingsModal = ref(false)

const bjTimeFmt = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  hour12: false,
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit'
})
const bjDateFmt = new Intl.DateTimeFormat('zh-CN', {
  timeZone: 'Asia/Shanghai',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
  weekday: 'short'
})

const beijingTime = ref(bjTimeFmt.format(new Date()))
const beijingDate = ref(bjDateFmt.format(new Date()))
let bjClockTimer: number | null = null

function updateBeijingClock() {
  const now = new Date()
  beijingTime.value = bjTimeFmt.format(now)
  beijingDate.value = bjDateFmt.format(now)
}

const themeOverrides = {
  common: {
    primaryColor: '#2dd4bf',
    primaryColorHover: '#5eead4',
    primaryColorPressed: '#14b8a6',
    bodyColor: '#0c1118',
    cardColor: '#131a24',
    modalColor: '#161f2c',
    popoverColor: '#192332'
  }
}

const navItems = [
  { path: '/', name: '今日作战台', icon: Flame },
  { path: '/focus', name: '专注沉浸室', icon: Timer },
  { path: '/vocab', name: '英语 FSRS', icon: BookOpen },
  { path: '/sentences', name: '长难句剥洋葱', icon: SplitSquareVertical },
  { path: '/journal', name: '放空随笔', icon: NotebookPen },
  { path: '/insights', name: '体检与路线', icon: Activity }
]

const miniTimerText = computed(() => {
  const m = Math.floor(timerStore.remainingSeconds / 60)
  const s = timerStore.remainingSeconds % 60
  return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`
})

const phaseOptions = computed(() =>
  phaseStore.phases.map((p) => ({
    label: `${p.phaseCode} · ${p.phaseName}`,
    key: p.phaseCode
  }))
)

async function handlePhaseMenuSelect(key: string) {
  if (key === '__AUTO__') {
    await phaseStore.resetAuto()
  } else {
    await phaseStore.overridePhase(key)
  }
}

async function toggleBufferMode(val: boolean) {
  await phaseStore.updateSettings({ bufferMode: val })
}

async function exportBackup() {
  const snap = await api.exportSnapshot()
  const blob = new Blob([JSON.stringify(snap, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `boyaos-snapshot-${new Date().toISOString().slice(0, 10)}.json`
  a.click()
  URL.revokeObjectURL(url)
}

useHotkeys((e) => {
  if (e.altKey && (e.key === 'a' || e.key === 'A')) {
    e.preventDefault()
    if (agentStore.open) {
      agentStore.open = false
    } else {
      agentStore.openWithFocus()
    }
  }
})

onMounted(async () => {
  updateBeijingClock()
  bjClockTimer = window.setInterval(updateBeijingClock, 1000)
  await phaseStore.refresh()
  await timerStore.initFromStorageAndServer()
})

onUnmounted(() => {
  if (bjClockTimer !== null) {
    clearInterval(bjClockTimer)
    bjClockTimer = null
  }
})
</script>

<template>
  <n-config-provider :theme="darkTheme" :theme-overrides="themeOverrides">
    <n-message-provider>
      <n-dialog-provider>
        <div class="app-shell">
          <!-- 顶部常驻控制条 -->
          <header class="top-bar">
            <div class="top-left">
              <div class="brand">
                <span class="brand-dot" />
                <span class="brand-name">筑塔 · BoyaOS</span>
              </div>
              <div v-if="phaseStore.current" class="countdown-pill boya-mono">
                <CalendarClock :size="14" />
                <span>距初试 {{ phaseStore.current.countdownDays }} 天</span>
              </div>
            </div>

            <div class="top-center" v-if="phaseStore.current">
              <n-dropdown
                trigger="click"
                :options="[...phaseOptions, { type: 'divider', key: 'd1' }, { label: '恢复按日期自动切换', key: '__AUTO__' }]"
                @select="handlePhaseMenuSelect"
              >
                <n-button size="small" secondary type="primary">
                  {{ phaseStore.displayPhase?.phaseCode }} · {{ phaseStore.displayPhase?.phaseName }}
                  <span class="mode-badge">({{ phaseStore.current.mode === 'AUTO' ? '自动' : '手动' }})</span>
                </n-button>
              </n-dropdown>

              <div class="buffer-toggle">
                <span class="buffer-label">缓冲模式</span>
                <n-switch
                  size="small"
                  :value="phaseStore.current.settings.bufferMode"
                  @update:value="toggleBufferMode"
                />
              </div>
            </div>

            <div class="top-right">
              <button
                v-if="timerStore.mode !== 'IDLE' && !timerStore.zenActive"
                class="mini-focus-pill boya-mono"
                @click="timerStore.zenActive = true"
                title="点击回到全屏禅意专注模式"
              >
                <span class="mini-dot" />
                <span>{{ timerStore.mode === 'REST' ? '恢复' : timerStore.subject }} {{ miniTimerText }}</span>
              </button>
              <div class="bj-clock-pill boya-mono" :title="`${beijingDate} · 北京时间 (UTC+8)`">
                <Clock :size="14" />
                <span>{{ beijingTime }}</span>
                <span class="bj-date">{{ beijingDate }}</span>
              </div>
              <n-button size="small" quaternary @click="showSettingsModal = true" title="阶段与模型配置">
                <template #icon><SlidersHorizontal :size="15" /></template>
                配置
              </n-button>
              <n-button size="small" quaternary @click="exportBackup" title="导出全量 JSON 备份">
                <template #icon><Download :size="15" /></template>
                备份
              </n-button>
              <n-button
                size="small"
                type="primary"
                secondary
                @click="agentStore.open ? (agentStore.open = false) : agentStore.openWithFocus()"
              >
                <template #icon><Sparkles :size="15" /></template>
                BoyaAgent (Alt+A)
              </n-button>
            </div>
          </header>

          <!-- 主工作区：左侧窄导航 + 主内容 -->
          <div class="workspace-body">
            <aside class="side-nav">
              <button
                v-for="item in navItems"
                :key="item.path"
                class="nav-btn"
                :class="{ active: route.path === item.path }"
                @click="router.push(item.path)"
              >
                <component :is="item.icon" :size="18" />
                <span>{{ item.name }}</span>
              </button>
            </aside>

            <main class="main-stage">
              <router-view />
            </main>
          </div>

          <AgentDrawer />
          <PhaseEditorModal v-model:show="showSettingsModal" />
          <ZenFocusOverlay />
        </div>
      </n-dialog-provider>
    </n-message-provider>
  </n-config-provider>
</template>

<style scoped>
.app-shell {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: var(--bg-canvas);
  overflow: hidden;
}

.top-bar {
  height: 54px;
  padding: 0 16px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #101620;
  border-bottom: 1px solid var(--border-subtle);
  flex-shrink: 0;
  gap: 8px;
  overflow-x: auto;
  overflow-y: hidden;
}

.top-left,
.top-center,
.top-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  white-space: nowrap;
}

.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 700;
  font-size: 15px;
  letter-spacing: 0.4px;
  white-space: nowrap;
}

.brand-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: var(--accent-jade);
  box-shadow: 0 0 10px var(--accent-jade);
}

.countdown-pill {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.1);
  padding: 3px 10px;
  border-radius: 999px;
  white-space: nowrap;
  flex-shrink: 0;
}

.mode-badge {
  margin-left: 4px;
  opacity: 0.78;
  font-size: 11px;
}

.buffer-toggle {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.08);
  white-space: nowrap;
  flex-shrink: 0;
}

.buffer-label {
  font-size: 12px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.bj-clock-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  background: rgba(148, 163, 184, 0.08);
  border: 1px solid var(--border-subtle);
  font-size: 13px;
  font-weight: 600;
  color: #f8fafc;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  flex-shrink: 0;
}

.mini-focus-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 10px;
  border-radius: 999px;
  background: rgba(45, 212, 191, 0.14);
  border: 1px solid rgba(45, 212, 191, 0.45);
  color: #5eead4;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
  flex-shrink: 0;
}

.mini-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #2dd4bf;
  box-shadow: 0 0 8px #2dd4bf;
}

.bj-date {
  font-size: 11px;
  font-weight: 400;
  color: var(--text-secondary);
}

@media (max-width: 1200px) {
  .bj-date {
    display: none;
  }
}

.workspace-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.side-nav {
  width: 156px;
  padding: 14px 10px;
  background: #0f151e;
  border-right: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex-shrink: 0;
}

.nav-btn {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--text-secondary);
  font-size: 13px;
  cursor: pointer;
  transition: all 0.15s ease;
  text-align: left;
}

.nav-btn:hover {
  background: rgba(148, 163, 184, 0.09);
  color: var(--text-primary);
}

.nav-btn.active {
  background: rgba(45, 212, 191, 0.14);
  color: #5eead4;
  font-weight: 600;
}

.main-stage {
  flex: 1;
  overflow-y: auto;
  padding: 18px 22px;
}

@media (max-width: 1024px) {
  .side-nav {
    width: 128px;
  }
}
</style>
