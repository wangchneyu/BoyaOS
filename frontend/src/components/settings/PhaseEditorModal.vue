<script setup lang="ts">
import { ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import { usePhaseStore } from '@/stores/phaseStore'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ (e: 'update:show', v: boolean): void }>()

const message = useMessage()
const phaseStore = usePhaseStore()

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
    message.success('全局节点、阶段边界与模型配置已保存')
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
    title="五阶段关键节点 & 模型配置"
    style="width: 780px; max-width: 94vw"
  >
    <div style="max-height: 70vh; overflow-y: auto; padding-right: 6px">
      <n-divider title-placement="left">全局考期与 FSRS 护栏</n-divider>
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

      <n-divider title-placement="left">BoyaAgent 模型网关设置</n-divider>
      <div class="grid-4">
        <n-form-item label="Base URL">
          <n-input v-model:value="llmBaseUrl" />
        </n-form-item>
        <n-form-item label="模型 ID">
          <n-input v-model:value="llmModel" />
        </n-form-item>
        <n-form-item label="本地代理 Host">
          <n-input v-model:value="llmProxyHost" placeholder="留空直连" />
        </n-form-item>
        <n-form-item label="代理端口">
          <n-input-number v-model:value="llmProxyPort" :min="0" :max="65535" style="width: 100%" />
        </n-form-item>
      </div>

      <n-divider title-placement="left">五阶段时间窗与科学参数（支持随时调整）</n-divider>
      <div v-for="p in phaseEdits" :key="p.phaseCode" class="phase-row">
        <div class="phase-row-head">
          <b>{{ p.phaseCode }} · {{ p.phaseName }}</b>
        </div>
        <div class="grid-5">
          <n-form-item label="开始日期">
            <n-input v-model:value="p.startDate" size="small" />
          </n-form-item>
          <n-form-item label="结束日期">
            <n-input v-model:value="p.endDate" size="small" />
          </n-form-item>
          <n-form-item label="专注(m)">
            <n-input-number v-model:value="p.focusMinutes" size="small" :min="15" :max="180" />
          </n-form-item>
          <n-form-item label="休息(m)">
            <n-input-number v-model:value="p.breakMinutes" size="small" :min="5" :max="45" />
          </n-form-item>
          <n-form-item label="留存率">
            <n-input-number v-model:value="p.targetRetention" size="small" :step="0.01" :min="0.75" :max="0.98" />
          </n-form-item>
        </div>
      </div>
    </div>

    <template #footer>
      <div style="display: flex; justify-content: flex-end; gap: 8px">
        <n-button @click="emit('update:show', false)">取消</n-button>
        <n-button type="primary" @click="saveAll">保存全部配置</n-button>
      </div>
    </template>
  </n-modal>
</template>

<style scoped>
.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
}
.grid-4 {
  display: grid;
  grid-template-columns: 1.5fr 1.2fr 1fr 0.8fr;
  gap: 10px;
}
.grid-5 {
  display: grid;
  grid-template-columns: 1.1fr 1.1fr 0.8fr 0.8fr 0.9fr;
  gap: 8px;
}
.phase-row {
  padding: 10px 12px;
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  margin-bottom: 10px;
  background: rgba(12, 17, 24, 0.4);
}
.phase-row-head {
  font-size: 13px;
  color: #5eead4;
  margin-bottom: 6px;
}
</style>
