<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import { CalendarRange, Compass, Cpu, DatabaseBackup, Download, ShieldAlert } from 'lucide-vue-next'
import { usePhaseStore } from '@/stores/phaseStore'
import { api } from '@/api'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ (e: 'update:show', v: boolean): void }>()

const message = useMessage()
const phaseStore = usePhaseStore()

type TabKey = 'status' | 'phases' | 'agent' | 'backup'
const activeTab = ref<TabKey>('status')
const exporting = ref(false)

const examDate = ref('2027-12-18')
const dailyNewLimit = ref(15)
const bufferReviewCap = ref(25)
const llmBaseUrl = ref('https://api.deepseek.com/v1')
const llmModel = ref('deepseek-v4.1-flash')
const llmProxyHost = ref('')
const llmProxyPort = ref(0)

const phaseEdits = ref<
  {
    phaseCode: string
    phaseName: string
    startDate: string
    endDate: string
    focusMinutes: number
    breakMinutes: number
    targetRetention: number
  }[]
>([])

const tabs: { key: TabKey; label: string; icon: typeof Compass }[] = [
  { key: 'status', label: '备考状态与护栏', icon: Compass },
  { key: 'phases', label: '五阶段时间窗', icon: CalendarRange },
  { key: 'agent', label: 'BoyaAgent 模型', icon: Cpu },
  { key: 'backup', label: '数据备份', icon: DatabaseBackup }
]

const phaseSelectOptions = computed(() => [
  { label: '按日期自动切换（推荐）', value: '__AUTO__' },
  ...phaseStore.phases.map((p) => ({
    label: `手动锁定：${p.phaseCode} · ${p.phaseName}`,
    value: p.phaseCode
  }))
])

const selectedPhaseMode = computed(() => {
  if (!phaseStore.current) return '__AUTO__'
  return phaseStore.current.mode === 'AUTO'
    ? '__AUTO__'
    : phaseStore.displayPhase?.phaseCode || '__AUTO__'
})

watch(
  () => props.show,
  (val) => {
    if (!val || !phaseStore.current) return
    const s = phaseStore.current.settings
    examDate.value = s.examDate
    dailyNewLimit.value = s.dailyNewLimit
    bufferReviewCap.value = s.bufferReviewCap
    llmBaseUrl.value = s.llmBaseUrl
    llmModel.value = s.llmModel
    llmProxyHost.value = s.llmProxyHost || ''
    llmProxyPort.value = s.llmProxyPort || 0
    phaseEdits.value = phaseStore.phases.map((p) => ({
      phaseCode: p.phaseCode,
      phaseName: p.phaseName,
      startDate: p.startDate,
      endDate: p.endDate,
      focusMinutes: p.focusMinutes,
      breakMinutes: p.breakMinutes,
      targetRetention: p.targetRetention
    }))
  }
)

async function handlePhaseModeChange(val: string) {
  if (val === '__AUTO__') {
    await phaseStore.resetAuto()
    message.success('已恢复按日期自动切换阶段')
  } else {
    await phaseStore.overridePhase(val)
    message.success(`已手动切换至 ${val}`)
  }
}

async function toggleBufferMode(val: boolean) {
  await phaseStore.updateSettings({ bufferMode: val })
  message.success(val ? '已开启缓冲模式（低负荷保底）' : '已关闭缓冲模式，恢复标准节奏')
}

async function exportBackup() {
  exporting.value = true
  try {
    const snap = await api.exportSnapshot()
    const blob = new Blob([JSON.stringify(snap, null, 2)], { type: 'application/json' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `boyaos-snapshot-${new Date().toISOString().slice(0, 10)}.json`
    a.click()
    URL.revokeObjectURL(url)
    message.success('全量 JSON 快照已导出')
  } finally {
    exporting.value = false
  }
}

async function saveAll() {
  try {
    await phaseStore.updateSettings({
      examDate: examDate.value,
      dailyNewLimit: dailyNewLimit.value,
      bufferReviewCap: bufferReviewCap.value,
      llmBaseUrl: llmBaseUrl.value,
      llmModel: llmModel.value,
      llmProxyHost: llmProxyHost.value,
      llmProxyPort: llmProxyPort.value
    })
    for (const p of phaseEdits.value) {
      await phaseStore.updatePhaseConfig(p.phaseCode, p)
    }
    message.success('全部设置已保存')
    emit('update:show', false)
  } catch (e) {
    message.error((e as Error).message)
  }
}
</script>

<template>
  <n-modal
    :show="show"
    @update:show="emit('update:show', $event)"
    preset="card"
    title="系统设置 · BoyaOS"
    style="width: 860px; max-width: 94vw"
  >
    <div class="settings-shell">
      <!-- 左侧设置导航 -->
      <aside class="settings-sidebar">
        <button
          v-for="t in tabs"
          :key="t.key"
          class="settings-tab"
          :class="{ active: activeTab === t.key }"
          @click="activeTab = t.key"
        >
          <component :is="t.icon" :size="16" />
          <span>{{ t.label }}</span>
        </button>
      </aside>

      <!-- 右侧设置内容（固定高度内滑动，v-show 切换零卡顿） -->
      <section class="settings-content">
        <!-- 1. 备考状态与护栏 -->
        <div v-show="activeTab === 'status'" class="tab-panel">
          <div class="panel-heading">当前阶段与状态模式</div>

          <div class="setting-card" v-if="phaseStore.current">
            <div class="setting-row">
              <div>
                <div class="setting-title">当前备考阶段</div>
                <div class="setting-desc">
                  当前生效：
                  <b style="color: #5eead4">
                    {{ phaseStore.displayPhase?.phaseCode }} · {{ phaseStore.displayPhase?.phaseName }}
                  </b>
                  （{{ phaseStore.current.mode === 'AUTO' ? '自动模式' : '手动锁定' }}）
                </div>
              </div>
              <n-select
                :value="selectedPhaseMode"
                :options="phaseSelectOptions"
                style="width: 240px"
                @update:value="handlePhaseModeChange"
              />
            </div>

            <div class="setting-divider" />

            <div class="setting-row">
              <div>
                <div class="setting-title">
                  缓冲模式
                  <n-tag
                    v-if="phaseStore.current.settings.bufferMode"
                    size="tiny"
                    type="warning"
                    :bordered="false"
                    style="margin-left: 6px"
                  >
                    已开启
                  </n-tag>
                </div>
                <div class="setting-desc">生病、高强度期末周或情绪低谷时开启，自动限制当日复习上限防止雪崩。</div>
              </div>
              <n-switch
                :value="phaseStore.current.settings.bufferMode"
                @update:value="toggleBufferMode"
              />
            </div>
          </div>

          <div class="panel-heading" style="margin-top: 18px">全局考期与 FSRS 护栏</div>
          <div class="setting-card">
            <div class="grid-3">
              <n-form-item label="28 初试目标日期">
                <n-input v-model:value="examDate" placeholder="YYYY-MM-DD" />
              </n-form-item>
              <n-form-item label="每日新词上限">
                <n-input-number v-model:value="dailyNewLimit" :min="0" :max="100" style="width: 100%" />
              </n-form-item>
              <n-form-item label="缓冲模式保底复习上限">
                <n-input-number v-model:value="bufferReviewCap" :min="5" :max="100" style="width: 100%" />
              </n-form-item>
            </div>
          </div>
        </div>

        <!-- 2. 五阶段时间窗 -->
        <div v-show="activeTab === 'phases'" class="tab-panel">
          <div class="panel-heading">五阶段时间窗与科学参数（内部滚动查看，支持随时调整）</div>
          <div v-for="p in phaseEdits" :key="p.phaseCode" class="phase-row">
            <div class="phase-row-head">
              <b>{{ p.phaseCode }} · {{ p.phaseName }}</b>
            </div>
            <div class="grid-5">
              <label class="mini-field">
                <span>开始日期</span>
                <n-input v-model:value="p.startDate" size="small" />
              </label>
              <label class="mini-field">
                <span>结束日期</span>
                <n-input v-model:value="p.endDate" size="small" />
              </label>
              <label class="mini-field">
                <span>专注(m)</span>
                <n-input-number v-model:value="p.focusMinutes" size="small" :min="15" :max="180" />
              </label>
              <label class="mini-field">
                <span>休息(m)</span>
                <n-input-number v-model:value="p.breakMinutes" size="small" :min="5" :max="45" />
              </label>
              <label class="mini-field">
                <span>留存率</span>
                <n-input-number v-model:value="p.targetRetention" size="small" :step="0.01" :min="0.75" :max="0.98" />
              </label>
            </div>
          </div>
        </div>

        <!-- 3. BoyaAgent 模型 -->
        <div v-show="activeTab === 'agent'" class="tab-panel">
          <div class="panel-heading">BoyaAgent 模型网关设置</div>
          <div class="setting-card">
            <div class="grid-2">
              <n-form-item label="OpenAI 兼容 Base URL">
                <n-input v-model:value="llmBaseUrl" placeholder="https://api.deepseek.com/v1" />
              </n-form-item>
              <n-form-item label="模型 ID">
                <n-input v-model:value="llmModel" placeholder="deepseek-v4.1-flash" />
              </n-form-item>
              <n-form-item label="本地代理 Host（可选）">
                <n-input v-model:value="llmProxyHost" placeholder="留空直连" />
              </n-form-item>
              <n-form-item label="本地代理端口">
                <n-input-number v-model:value="llmProxyPort" :min="0" :max="65535" style="width: 100%" />
              </n-form-item>
            </div>
            <div class="hint-box">
              <ShieldAlert :size="15" color="#5eead4" />
              <span>API Key 请通过环境变量 <code>BOYA_LLM_API_KEY</code> 注入，前端与数据库均不明文落盘密钥。</span>
            </div>
          </div>
        </div>

        <!-- 4. 数据备份 -->
        <div v-show="activeTab === 'backup'" class="tab-panel">
          <div class="panel-heading">本地数据备份与快照导出</div>
          <div class="setting-card">
            <div class="setting-row">
              <div>
                <div class="setting-title">导出全量 JSON 快照</div>
                <div class="setting-desc">包含五阶段配置、专注记录、英语 FSRS 词库与复习历史、放空随笔，可用于跨设备迁移或定期冷备。</div>
              </div>
              <n-button type="primary" :loading="exporting" @click="exportBackup">
                <template #icon><Download :size="15" /></template>
                导出 JSON 备份
              </n-button>
            </div>
          </div>
        </div>
      </section>
    </div>

    <template #footer>
      <div style="display: flex; justify-content: flex-end; gap: 8px">
        <n-button @click="emit('update:show', false)">关闭</n-button>
        <n-button type="primary" @click="saveAll">保存全部配置</n-button>
      </div>
    </template>
  </n-modal>
</template>

<style scoped>
.settings-shell {
  display: grid;
  grid-template-columns: 176px 1fr;
  gap: 18px;
  height: min(460px, 66vh);
  overflow: hidden;
}

.settings-sidebar {
  display: flex;
  flex-direction: column;
  gap: 6px;
  border-right: 1px solid var(--border-subtle);
  padding-right: 14px;
}

.settings-tab {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 12px;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--text-secondary);
  font-size: 13px;
  cursor: pointer;
  text-align: left;
  transition: all 0.15s ease;
}

.settings-tab:hover {
  background: rgba(148, 163, 184, 0.08);
  color: var(--text-primary);
}

.settings-tab.active {
  background: rgba(45, 212, 191, 0.14);
  color: #5eead4;
  font-weight: 600;
}

.settings-content {
  height: 100%;
  min-height: 0;
  overflow-y: auto;
  padding-right: 8px;
}

.mini-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 11px;
  color: var(--text-secondary);
}

.panel-heading {
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
  margin-bottom: 10px;
}

.setting-card {
  padding: 16px;
  border-radius: 12px;
  border: 1px solid var(--border-subtle);
  background: rgba(12, 17, 24, 0.5);
}

.setting-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
}

.setting-title {
  font-size: 14px;
  font-weight: 600;
  color: #f1f5f9;
  display: flex;
  align-items: center;
}

.setting-desc {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 4px;
  line-height: 1.5;
}

.setting-divider {
  height: 1px;
  background: var(--border-subtle);
  margin: 14px 0;
}

.hint-box {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 8px;
  background: rgba(45, 212, 191, 0.08);
  border: 1px solid rgba(45, 212, 191, 0.2);
  font-size: 12px;
  color: var(--text-secondary);
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}

.grid-5 {
  display: grid;
  grid-template-columns: 1.1fr 1.1fr 0.8fr 0.8fr 0.9fr;
  gap: 8px;
}

.phase-row {
  padding: 10px 12px;
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  margin-bottom: 10px;
  background: rgba(12, 17, 24, 0.45);
}

.phase-row-head {
  font-size: 13px;
  color: #5eead4;
  margin-bottom: 6px;
}
</style>
