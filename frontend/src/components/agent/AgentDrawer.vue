<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import { CloudSun, Copy, KeyRound, Maximize2, Minimize2, Pin, Plus, Send, Sparkles, Trash2 } from 'lucide-vue-next'
import MarkdownView from '@/components/common/MarkdownView.vue'
import { useAgentStore } from '@/stores/agentStore'
import { usePhaseStore } from '@/stores/phaseStore'
import { api } from '@/api'
import type { CompanionBriefing } from '@/types'

const message = useMessage()
const agentStore = useAgentStore()
const phaseStore = usePhaseStore()

const inputText = ref('')
const showKeyConfig = ref(false)
const keyDraft = ref(agentStore.localApiKey)
const msgBoxRef = ref<HTMLElement | null>(null)
const importingActionIds = ref<Set<number>>(new Set())
const writingNodeIds = ref<Set<number>>(new Set())
const briefing = ref<CompanionBriefing | null>(null)

const focusedNodeId = computed<number | null>(() => {
  const raw = agentStore.focusContext?.nodeId
  return typeof raw === 'number' && raw > 0 ? raw : null
})

async function appendToFocusedGraphNode(msgId: number, content: string) {
  const nodeId = focusedNodeId.value
  if (!nodeId || writingNodeIds.value.has(msgId)) return
  writingNodeIds.value.add(msgId)
  try {
    const graph = await api.getGraph()
    const node = graph.nodes.find((n) => n.id === nodeId)
    if (!node) {
      message.error('未找到对应 408 节点')
      return
    }
    const base = (node.noteMd || '').trim()
    const nextNote = base
      ? `${base}\n\n---\n### BoyaAgent 补充\n${content.trim()}`
      : content.trim()
    await api.updateGraphNode(nodeId, { noteMd: nextNote })
    window.dispatchEvent(new CustomEvent('boya:graph-note-updated', { detail: { nodeId, noteMd: nextNote } }))
    message.success(`已追加写入「${node.title}」节点笔记`)
  } catch (e) {
    message.error('写入节点失败：' + (e as Error).message)
  } finally {
    writingNodeIds.value.delete(msgId)
  }
}

watch(
  () => agentStore.open,
  async (isOpen) => {
    if (isOpen) {
      try {
        briefing.value = await api.getBriefing()
      } catch {
        briefing.value = null
      }
    }
  }
)

const quickPrompts = computed(() => {
  switch (agentStore.contextDomain) {
    case 'VOCAB':
      return ['用词根逻辑对比讲解当前词', '为当前词新造2条真题语境例句并生成入库卡片']
    case 'SENTENCE':
      return ['把这句的从句和修饰关系再拆细一点', '用类似结构再出1句英一长难句并生成入库卡片']
    case 'CS408':
      return ['把当前 408 节点和它相连的跨科考点串联讲透', '针对这个节点出 1 道北大 408 风格综合思考题']
    case 'WEEKLY':
      return ['结合我本周专注、睡眠与饮食状态做一次深度体检', '针对我的顽固词出一段小故事串联']
    default:
      return [
        '结合我最近睡眠、天气和学习节奏，给今天提个安排建议',
        '中午吃什么能稳住下午 408 不晕碳？',
        '看看我本周偏科和顽固词情况'
      ]
  }
})

watch(
  () => agentStore.messages.length,
  async () => {
    await nextTick()
    if (msgBoxRef.value) {
      msgBoxRef.value.scrollTop = msgBoxRef.value.scrollHeight
    }
  }
)

function saveKey() {
  agentStore.setLocalApiKey(keyDraft.value)
  showKeyConfig.value = false
  message.success('本地 API Key 已保存在浏览器（不会同步到 Git）')
}

async function copyPromptFallback() {
  const { prompt } = await api.getPromptPreview(agentStore.focusSummaryText, inputText.value)
  await navigator.clipboard.writeText(prompt)
  message.success('已复制完整上下文 Prompt，可直接粘贴给外部任意 AI')
}

async function handleSend(text?: string) {
  const payload = (text ?? inputText.value).trim()
  if (!payload) return
  if (!text) inputText.value = ''
  await agentStore.sendMessage(payload)
}

async function confirmImportAction(msgId: number, action: { kind: 'VOCAB' | 'SENTENCE'; items: Record<string, unknown>[] }) {
  if (importingActionIds.value.has(msgId)) return
  importingActionIds.value.add(msgId)
  try {
    if (action.kind === 'VOCAB') {
      const res = await api.importVocabPack(action.items)
      message.success(`已确认入库：新增 ${res.created} 词，合并新例句 ${res.merged} 词`)
    } else {
      const res = await api.importSentences(action.items)
      message.success(`已确认入库：新增 ${res.created} 句长难句`)
    }
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    importingActionIds.value.delete(msgId)
  }
}
</script>

<template>
  <n-drawer
    v-model:show="agentStore.open"
    :width="agentStore.fullscreen ? '88vw' : 430"
    placement="right"
    :mask-closable="true"
  >
    <n-drawer-content closable>
      <template #header>
        <div class="drawer-head">
          <div style="display: flex; align-items: center; gap: 8px">
            <Sparkles :size="16" color="#2dd4bf" />
            <span>博雅陪伴 · BoyaAgent</span>
            <n-tag size="tiny" :bordered="false" type="success">
              {{ phaseStore.current?.settings.llmModel || 'deepseek-v4.1-flash' }}
            </n-tag>
          </div>
          <div style="display: flex; gap: 4px">
            <n-button size="tiny" quaternary @click="showKeyConfig = !showKeyConfig" title="配置本地 API Key">
              <template #icon><KeyRound :size="14" /></template>
            </n-button>
            <n-button size="tiny" quaternary @click="agentStore.fullscreen = !agentStore.fullscreen" title="切换宽屏">
              <template #icon>
                <Minimize2 v-if="agentStore.fullscreen" :size="14" />
                <Maximize2 v-else :size="14" />
              </template>
            </n-button>
          </div>
        </div>
      </template>

      <div class="drawer-body">
        <!-- 本地临时 API Key 配置 -->
        <div v-if="showKeyConfig" class="key-box">
          <div style="font-size: 12px; color: var(--text-secondary); margin-bottom: 6px">
            本地临时 API Key（仅存当前浏览器 localStorage，不入 Git；也可设置环境变量 BOYA_LLM_API_KEY）
          </div>
          <div style="display: flex; gap: 6px">
            <n-input v-model:value="keyDraft" type="password" size="small" placeholder="sk-..." />
            <n-button size="small" type="primary" @click="saveKey">保存</n-button>
          </div>
        </div>

        <!-- 顶部透明上下文感知条 -->
        <div class="context-pill-bar">
          <div class="ctx-line" v-if="agentStore.studyContext">
            <span>{{ agentStore.studyContext.activePhaseCode }}</span>
            <span>· 7日输出 {{ agentStore.studyContext.weeklyBalance.deepBlocks }}块</span>
            <span v-if="agentStore.studyContext.wellnessContext?.avgSleepHours">
              · 均睡 {{ agentStore.studyContext.wellnessContext.avgSleepHours }}h
            </span>
            <span v-if="agentStore.studyContext.wellnessContext?.weather?.online">
              · {{ agentStore.studyContext.wellnessContext.weather.city }} {{ agentStore.studyContext.wellnessContext.weather.condition }}
            </span>
            <span class="non-block-tag">吃穿住行学全维陪伴</span>
          </div>
          <div v-if="agentStore.focusSummaryText" class="focus-line">
            当前屏幕焦点：{{ agentStore.focusSummaryText }}
          </div>
          <div class="ctx-actions">
            <n-button size="tiny" secondary @click="copyPromptFallback">
              <template #icon><Copy :size="12" /></template>
              一键复制上下文 Prompt（免 Key 保底）
            </n-button>
            <n-button size="tiny" quaternary @click="agentStore.startNewSession()">
              <template #icon><Plus :size="12" /></template>
              新会话
            </n-button>
          </div>
        </div>

        <!-- 历史会话快速切换 -->
        <div v-if="agentStore.sessions.length > 0" class="session-strip">
          <n-tag
            v-for="s in agentStore.sessions.slice(0, 6)"
            :key="s.id"
            size="small"
            checkable
            :checked="agentStore.activeSessionId === s.id"
            @click="agentStore.loadSession(s.id)"
          >
            {{ s.title }}
            <Trash2
              :size="11"
              style="margin-left: 5px; opacity: 0.65; vertical-align: middle"
              @click.stop="agentStore.removeSession(s.id)"
            />
          </n-tag>
        </div>

        <!-- 对话流 -->
        <div ref="msgBoxRef" class="msg-list">
          <div v-if="agentStore.messages.length === 0" class="empty-hint">
            <div v-if="briefing" class="briefing-card">
              <div class="bf-head">
                <CloudSun :size="14" color="#5eead4" />
                <span>今日陪伴简报 · {{ briefing.phaseName }}</span>
              </div>
              <p v-for="(line, idx) in briefing.lines" :key="idx" class="bf-line">{{ line }}</p>
            </div>
            <p v-else>你好！我是专属于「筑塔 · BoyaOS」的全维个人考研陪伴 BoyaAgent。</p>
            <p style="margin-top: 6px; opacity: 0.85">
              学习（英一/数一/408图谱）、睡眠与华为手表复盘、午餐防晕碳、穿衣带伞或情绪减压，都可以直接聊。
            </p>
          </div>

          <div v-for="m in agentStore.messages" :key="m.id" class="msg-item" :class="m.role">
            <div class="msg-bubble">
              <pre v-if="m.role === 'user'" class="msg-text">{{ m.content }}</pre>
              <MarkdownView v-else :content="m.content" empty-text="思考中..." />
              <div
                v-if="m.role === 'assistant' && !agentStore.streaming && focusedNodeId && m.content.trim()"
                class="node-writeback-bar"
              >
                <n-button
                  size="tiny"
                  quaternary
                  type="primary"
                  :loading="writingNodeIds.has(m.id)"
                  @click="appendToFocusedGraphNode(m.id, m.content)"
                >
                  <template #icon><Pin :size="12" /></template>
                  追加到当前 408 节点笔记
                </n-button>
              </div>
              <div v-if="m.actionPayload" class="action-confirm-box">
                <span style="font-size: 12px; color: #5eead4">
                  已校验结构化卡片（{{ m.actionPayload.kind === 'VOCAB' ? '词汇/例句包' : '长难句' }} · {{ m.actionPayload.items?.length || 0 }} 条）
                </span>
                <n-button
                  size="tiny"
                  type="primary"
                  :loading="importingActionIds.has(m.id)"
                  @click="confirmImportAction(m.id, m.actionPayload)"
                >
                  ✦ 确认写入词库
                </n-button>
              </div>
            </div>
          </div>

          <div v-if="agentStore.activeToolHint" class="tool-hint">
            {{ agentStore.activeToolHint }}
          </div>
        </div>

        <!-- 底部快捷意图胶囊 + 输入框 -->
        <div class="composer">
          <div class="quick-chips">
            <n-button
              v-for="qp in quickPrompts"
              :key="qp"
              size="tiny"
              dashed
              @click="handleSend(qp)"
            >
              {{ qp }}
            </n-button>
          </div>
          <div class="input-row">
            <n-input
              v-model:value="inputText"
              type="textarea"
              :autosize="{ minRows: 2, maxRows: 4 }"
              placeholder="输入问题（Enter 发送，Shift+Enter 换行）..."
              @keydown.enter.exact.prevent="handleSend()"
            />
            <n-button
              type="primary"
              :loading="agentStore.streaming"
              style="height: auto"
              @click="handleSend()"
            >
              <template #icon><Send :size="15" /></template>
            </n-button>
          </div>
        </div>
      </div>
    </n-drawer-content>
  </n-drawer>
</template>

<style scoped>
.drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.drawer-body {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 90px);
  gap: 10px;
}

.key-box,
.context-pill-bar {
  background: rgba(25, 34, 48, 0.8);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 10px 12px;
}

.ctx-line {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 11px;
  color: var(--text-secondary);
}

.non-block-tag {
  color: #5eead4;
}

.focus-line {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.ctx-actions {
  margin-top: 8px;
  display: flex;
  justify-content: space-between;
  gap: 6px;
}

.session-strip {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.msg-list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-right: 4px;
}

.empty-hint {
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.7;
  padding: 14px;
  border: 1px dashed var(--border-subtle);
  border-radius: 10px;
}

.briefing-card {
  padding: 10px 12px;
  border-radius: 9px;
  background: rgba(45, 212, 191, 0.08);
  border: 1px solid rgba(45, 212, 191, 0.25);
}

.bf-head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  color: #5eead4;
  margin-bottom: 6px;
}

.bf-line {
  margin: 4px 0;
  font-size: 12px;
  color: #e2e8f0;
  line-height: 1.55;
}

.msg-item {
  display: flex;
}

.msg-item.user {
  justify-content: flex-end;
}

.msg-bubble {
  max-width: 92%;
  padding: 10px 12px;
  border-radius: 10px;
  background: #17202d;
  border: 1px solid var(--border-subtle);
}

.msg-item.user .msg-bubble {
  background: rgba(45, 212, 191, 0.14);
  border-color: rgba(45, 212, 191, 0.35);
}

.msg-text {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.6;
}

.action-confirm-box {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--border-subtle);
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.node-writeback-bar {
  margin-top: 8px;
  padding-top: 6px;
  border-top: 1px dashed rgba(45, 212, 191, 0.22);
  display: flex;
  justify-content: flex-end;
}

.tool-hint {
  font-size: 12px;
  color: #5eead4;
  padding-left: 4px;
}

.composer {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 6px;
  border-top: 1px solid var(--border-subtle);
}

.quick-chips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.input-row {
  display: flex;
  gap: 8px;
}
</style>
