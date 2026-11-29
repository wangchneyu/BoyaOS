<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useMessage } from 'naive-ui'
import { BookOpen, Eye, EyeOff, FolderTree, Search, Sparkles, Upload, Volume2 } from 'lucide-vue-next'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import { useEnglishTimerStore } from '@/stores/englishTimerStore'
import { useHotkeys } from '@/composables/useHotkeys'
import { speakEnglish } from '@/composables/useSpeech'
import NeuralReplayOverlay from '@/components/fsrs/NeuralReplayOverlay.vue'
import type { DueQueueResponse, FsrsCardView, RootFamilySummary } from '@/types'

const message = useMessage()
const agentStore = useAgentStore()
const englishTimer = useEnglishTimerStore()

const queue = ref<DueQueueResponse | null>(null)
const currentIndex = ref(0)
const flipped = ref(false)
const clozeBlindMode = ref(false)
const interleaved = ref(true)
const showRootDrawer = ref(false)
const showSearchDrawer = ref(false)
const showImportModal = ref(false)
const showReplayOverlay = ref(false)
const cardsSinceReplay = ref(0)

const rootFamilies = ref<RootFamilySummary[]>([])
const searchKeyword = ref('')
const searchSuspendedOnly = ref(false)
const searchResults = ref<FsrsCardView[]>([])
const importJsonText = ref(`[
  {
    "word": "subscribe",
    "phonetic": "/səbˈskraɪb/",
    "rootText": "scribe / script",
    "examples": [
      { "en": "Critics refused to subscribe to the simplified narrative.", "highlight": "subscribe", "source": "手动增补" }
    ],
    "contextMeaning": "赞同、支持（观点）",
    "polysemyWarning": "常考 subscribe to a view（赞同某观点）",
    "rootBreakdown": "sub-(下面) + scribe(写) → 在下面签名表示赞同",
    "memoryHook": "下面签字 = 赞同",
    "collocations": ["subscribe to"]
  }
]`)

const activeCard = computed(() => {
  if (!queue.value || currentIndex.value >= queue.value.cards.length) return null
  return queue.value.cards[currentIndex.value]
})

const activeExample = computed(() => {
  const examples = activeCard.value?.frontPayload.examples || []
  if (!examples.length) return null
  const idx = (activeCard.value?.reps || 0) % examples.length
  return examples[idx]
})

const highlightedParts = computed(() => {
  const ex = activeExample.value
  if (!ex) return []
  const target = ex.highlight || activeCard.value?.frontPayload.word || ''
  if (!target) return [{ text: ex.en, isTarget: false }]
  const reg = new RegExp(`(${target.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')})`, 'i')
  return ex.en.split(reg).map((part) => ({
    text: part,
    isTarget: part.toLowerCase() === target.toLowerCase()
  }))
})

async function loadQueue() {
  queue.value = await api.getDueQueue('EN_VOCAB', interleaved.value)
  currentIndex.value = 0
  flipped.value = false
  syncAgentFocus()
}

function syncAgentFocus() {
  if (!activeCard.value) {
    agentStore.setPageFocus('VOCAB', null, '英语词汇队列已清空')
    return
  }
  agentStore.setPageFocus(
    'VOCAB',
    {
      word: activeCard.value.frontPayload.word,
      example: activeExample.value?.en,
      contextMeaning: activeCard.value.backPayload.contextMeaning,
      lapses: activeCard.value.lapses
    },
    `词汇卡：${activeCard.value.frontPayload.word}`
  )
}

async function rate(rating: number) {
  if (!activeCard.value) return
  if (!flipped.value) {
    flipped.value = true
    return
  }
  const res = await api.reviewCard(activeCard.value.id, rating, interleaved.value)
  if (rating === 1) {
    // Again: 重排到当前队列末尾以便立刻再巩固一次
    queue.value?.cards.push(res.card)
  }
  currentIndex.value++
  flipped.value = false
  cardsSinceReplay.value++
  syncAgentFocus()

  if (cardsSinceReplay.value >= 10) {
    cardsSinceReplay.value = 0
    showReplayOverlay.value = true
  }
}

async function handleReplayDone() {
  showReplayOverlay.value = false
  await api.incrementNeuralReplay()
}

async function suspendCurrent() {
  if (!activeCard.value) return
  const word = activeCard.value.frontPayload.word
  await api.toggleSuspend(activeCard.value.id, true)
  message.info(`已永久挂起「${word}」（可在词库检索中随时恢复）`)
  currentIndex.value++
  flipped.value = false
  syncAgentFocus()
}

async function openRootDrawer() {
  showRootDrawer.value = true
  if (rootFamilies.value.length === 0) {
    rootFamilies.value = await api.listRoots()
  }
}

async function runSearch() {
  searchResults.value = await api.searchCards('EN_VOCAB', searchKeyword.value, searchSuspendedOnly.value)
}

async function toggleSuspendInSearch(card: FsrsCardView) {
  await api.toggleSuspend(card.id, !card.suspended)
  await runSearch()
  await loadQueue()
}

async function submitImport() {
  try {
    const items = JSON.parse(importJsonText.value)
    if (!Array.isArray(items)) throw new Error('顶层必须是 JSON 数组')
    const res = await api.importVocabPack(items)
    showImportModal.value = false
    message.success(`导入成功：新增 ${res.created} 词，合并新例句 ${res.merged} 词`)
    await loadQueue()
  } catch (e) {
    message.error('JSON 格式或导入失败：' + (e as Error).message)
  }
}

useHotkeys((e) => {
  if (e.key === 'Escape') {
    showImportModal.value = false
    showSearchDrawer.value = false
    showRootDrawer.value = false
    return
  }
  if (showImportModal.value || showSearchDrawer.value || showReplayOverlay.value) return
  englishTimer.markActivity()
  if (e.key === 'b' || e.key === 'B') {
    clozeBlindMode.value = !clozeBlindMode.value
    return
  }
  if (e.key === 't' || e.key === 'T') {
    if (showRootDrawer.value) showRootDrawer.value = false
    else void openRootDrawer()
    return
  }
  if (!activeCard.value) return
  if (e.code === 'Space') {
    e.preventDefault()
    flipped.value = !flipped.value
  } else if (e.key === 'Enter' && flipped.value) {
    e.preventDefault()
    void rate(3)
  } else if (e.key === '1') void rate(1)
  else if (e.key === '2') void rate(2)
  else if (e.key === '3') void rate(3)
  else if (e.key === '4') void rate(4)
  else if (e.key === 'r' || e.key === 'R') {
    speakEnglish(activeCard.value.frontPayload.word || '')
  } else if (e.key === 'e' || e.key === 'E') {
    if (activeExample.value?.en) speakEnglish(activeExample.value.en)
  } else if (e.key === 's' || e.key === 'S') {
    void suspendCurrent()
  }
})

onMounted(async () => {
  await Promise.all([loadQueue(), englishTimer.startTracking()])
})

onUnmounted(() => {
  void englishTimer.stopTracking()
})
</script>

<template>
  <div class="vocab-page">
    <div class="vocab-toolbar boya-card">
      <div class="tb-left" v-if="queue">
        <span class="boya-mono en-timer-pill" :class="{ active: englishTimer.isActive }">
          <i class="en-dot" />
          今日英语专注 {{ englishTimer.formattedTime }}
        </span>
        <n-tag v-if="queue.bufferMode" type="warning" size="small">缓冲模式：仅推高危到期卡</n-tag>
        <span class="boya-mono tb-stat">待复习 {{ queue.dueTotal }} · 新词池 {{ queue.newTotal }} · 今日已刷 {{ queue.reviewedToday }}</span>
        <span class="boya-mono tb-stat">目标留存 {{ Math.round(queue.targetRetention * 100) }}%</span>
      </div>

      <div class="tb-right">
        <n-button size="small" secondary @click="clozeBlindMode = !clozeBlindMode">
          <template #icon>
            <EyeOff v-if="clozeBlindMode" :size="14" />
            <Eye v-else :size="14" />
          </template>
          {{ clozeBlindMode ? '语境挖空盲测：开' : '语境挖空盲测：关' }}
        </n-button>
        <n-button size="small" secondary @click="interleaved = !interleaved; loadQueue()">
          交错混排：{{ interleaved ? '开' : '关' }}
        </n-button>
        <n-button size="small" secondary @click="openRootDrawer">
          <template #icon><FolderTree :size="14" /></template>
          词根继承树
        </n-button>
        <n-button size="small" secondary @click="showSearchDrawer = true; runSearch()">
          <template #icon><Search :size="14" /></template>
          检索/挂起管理
        </n-button>
        <n-button size="small" type="primary" secondary @click="showImportModal = true">
          <template #icon><Upload :size="14" /></template>
          批量导入
        </n-button>
      </div>
    </div>

    <!-- 中央无干扰卡片舞台 -->
    <div class="card-stage">
      <div v-if="!activeCard" class="boya-card empty-stage">
        <BookOpen :size="36" color="#2dd4bf" />
        <h3>今日英语词汇 FSRS 队列已清零！</h3>
        <p>高留存不是靠死熬时长，而是精准清零当天记忆临界点。</p>
        <n-button type="primary" secondary @click="loadQueue">重新检查队列</n-button>
      </div>

      <div v-else class="boya-card flashcard">
        <div class="fc-meta">
          <div style="display: flex; gap: 6px; align-items: center">
            <n-tag size="tiny" :bordered="false" type="info">{{ activeCard.subjectTag }}</n-tag>
            <n-tag v-if="activeCard.rootFamily" size="tiny" :bordered="false" type="success">
              词根：{{ activeCard.rootFamily.rootText }}
            </n-tag>
            <n-tag v-if="activeCard.lapses >= 2" size="tiny" type="error">顽固词 · 遗忘{{ activeCard.lapses }}次</n-tag>
          </div>
          <div style="display: flex; gap: 6px; align-items: center">
            <span class="boya-mono" style="font-size: 11px; color: var(--text-secondary)">
              进度 {{ currentIndex + 1 }} / {{ queue?.cards.length }} · 例句轮换 #{{ (activeCard.reps % (activeCard.frontPayload.examples?.length || 1)) + 1 }}
            </span>
            <n-button
              size="tiny"
              quaternary
              @click="agentStore.openWithFocus('VOCAB', { word: activeCard.frontPayload.word, example: activeExample?.en }, `词汇卡：${activeCard.frontPayload.word}`)"
            >
              <template #icon><Sparkles :size="13" /></template>
              问助教
            </n-button>
          </div>
        </div>

        <div class="word-hero">
          <span class="word-text">{{ clozeBlindMode && !flipped ? '________' : activeCard.frontPayload.word }}</span>
          <span class="phonetic boya-mono">{{ activeCard.frontPayload.phonetic }}</span>
          <n-button circle size="small" quaternary @click="speakEnglish(activeCard.frontPayload.word || '')">
            <template #icon><Volume2 :size="16" /></template>
          </n-button>
        </div>

        <div class="example-box" v-if="activeExample">
          <p class="example-en">
            <template v-for="(part, idx) in highlightedParts" :key="idx">
              <span v-if="part.isTarget" class="hl-word">
                {{ clozeBlindMode && !flipped ? '______' : part.text }}
              </span>
              <span v-else>{{ part.text }}</span>
            </template>
          </p>
          <span class="example-src">{{ activeExample.source }}</span>
        </div>

        <div v-if="!flipped" class="flip-prompt">
          <n-button type="primary" size="large" @click="flipped = true">
            先在脑中提取该词在句中的含义 · 按 Space 翻面
          </n-button>
        </div>

        <div v-else class="back-panel">
          <div class="meaning-main">{{ activeCard.backPayload.contextMeaning }}</div>
          <div v-if="activeCard.backPayload.polysemyWarning" class="poly-alert">
            ⚠️ 熟词僻义警戒：{{ activeCard.backPayload.polysemyWarning }}
          </div>
          <div class="detail-row" v-if="activeCard.backPayload.rootBreakdown">
            <b>词根拆解：</b>{{ activeCard.backPayload.rootBreakdown }}
          </div>
          <div class="detail-row" v-if="activeCard.backPayload.memoryHook">
            <b>记忆钩子：</b>{{ activeCard.backPayload.memoryHook }}
          </div>
          <div class="detail-row" v-if="activeCard.backPayload.collocations?.length">
            <b>高频搭配：</b>
            <n-tag v-for="c in activeCard.backPayload.collocations" :key="c" size="tiny" style="margin-right: 6px">{{ c }}</n-tag>
          </div>

          <div class="rate-bar">
            <n-button type="error" secondary @click="rate(1)">
              1 重来 ({{ activeCard.intervalPreviews[1] }})
            </n-button>
            <n-button type="warning" secondary @click="rate(2)">
              2 困难 ({{ activeCard.intervalPreviews[2] }})
            </n-button>
            <n-button type="primary" @click="rate(3)">
              3 良好 ({{ activeCard.intervalPreviews[3] }})
            </n-button>
            <n-button type="success" secondary @click="rate(4)">
              4 简单 ({{ activeCard.intervalPreviews[4] }})
            </n-button>
            <n-button quaternary size="small" @click="suspendCurrent">S 永久挂起</n-button>
          </div>
        </div>

        <div class="hotkey-legend boya-mono">
          <span><b>Space</b> 翻面</span>
          <span><b>1-4</b> 评分</span>
          <span><b>Enter</b> 良好</span>
          <span><b>R</b> 读词</span>
          <span><b>E</b> 读例句</span>
          <span><b>B</b> 挖空盲测</span>
          <span><b>T</b> 词根树</span>
          <span><b>S</b> 挂起</span>
        </div>
      </div>
    </div>

    <!-- 词根继承树侧滑抽屉 -->
    <n-drawer v-model:show="showRootDrawer" :width="420" placement="right">
      <n-drawer-content title="词根继承家族树（用 OOP 思维串联记词）" closable>
        <div v-for="rf in rootFamilies" :key="rf.root.id" class="root-block">
          <div class="root-head">
            <b style="color: #5eead4">{{ rf.root.rootText }}</b>
            <span>{{ rf.root.coreMeaning }}</span>
          </div>
          <p class="root-note">{{ rf.root.logicNote }}</p>
          <div class="root-words">
            <n-tag
              v-for="w in rf.words"
              :key="w.cardId"
              size="small"
              :type="w.suspended ? 'default' : 'info'"
            >
              {{ w.word }} · {{ w.contextMeaning.slice(0, 10) }}
            </n-tag>
          </div>
        </div>
      </n-drawer-content>
    </n-drawer>

    <!-- 检索与挂起词恢复抽屉 -->
    <n-drawer v-model:show="showSearchDrawer" :width="440" placement="right">
      <n-drawer-content title="词库检索与挂起词恢复" closable>
        <div style="display: flex; gap: 8px; margin-bottom: 12px">
          <n-input v-model:value="searchKeyword" placeholder="搜索单词或释义" @keydown.enter="runSearch" />
          <n-checkbox v-model:checked="searchSuspendedOnly" @update:checked="runSearch">仅看已挂起</n-checkbox>
          <n-button type="primary" size="small" @click="runSearch">搜</n-button>
        </div>
        <div v-for="c in searchResults" :key="c.id" class="search-row">
          <div>
            <b>{{ c.frontPayload.word }}</b>
            <span style="margin-left: 8px; font-size: 12px; color: var(--text-secondary)">
              {{ c.backPayload.contextMeaning }}
            </span>
          </div>
          <n-button size="tiny" :type="c.suspended ? 'primary' : 'default'" @click="toggleSuspendInSearch(c)">
            {{ c.suspended ? '恢复队列' : '挂起' }}
          </n-button>
        </div>
      </n-drawer-content>
    </n-drawer>

    <!-- 批量 JSON 导入弹窗 -->
    <n-modal v-model:show="showImportModal" preset="card" title="零笔记批量导入词库 (JSON)" style="width: 620px">
      <n-input v-model:value="importJsonText" type="textarea" :autosize="{ minRows: 10, maxRows: 18 }" />
      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showImportModal = false">取消</n-button>
          <n-button type="primary" @click="submitImport">导入 PostgreSQL</n-button>
        </div>
      </template>
    </n-modal>

    <NeuralReplayOverlay :visible="showReplayOverlay" @done="handleReplayDone" />
  </div>
</template>

<style scoped>
.vocab-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.vocab-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.tb-left,
.tb-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.tb-stat {
  font-size: 12px;
  color: var(--text-secondary);
}

.en-timer-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  padding: 3px 10px;
  border-radius: 999px;
  background: rgba(245, 158, 11, 0.12);
  color: #fbbf24;
  border: 1px solid rgba(245, 158, 11, 0.3);
}

.en-timer-pill.active {
  background: rgba(45, 212, 191, 0.12);
  color: #5eead4;
  border-color: rgba(45, 212, 191, 0.35);
}

.en-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: currentColor;
}

.hotkey-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 11px;
  color: var(--text-secondary);
  padding-top: 8px;
  border-top: 1px dashed var(--border-subtle);
}

.hotkey-legend b {
  color: #5eead4;
}

.card-stage {
  display: flex;
  justify-content: center;
  padding-top: 8px;
}

.empty-stage {
  max-width: 520px;
  width: 100%;
  text-align: center;
  padding: 48px 24px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.flashcard {
  max-width: 780px;
  width: 100%;
  padding: 26px 28px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.fc-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.word-hero {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.word-text {
  font-size: 36px;
  font-weight: 700;
  letter-spacing: 0.5px;
}

.phonetic {
  font-size: 15px;
  color: var(--text-secondary);
}

.example-box {
  background: rgba(12, 17, 24, 0.7);
  border-left: 3px solid #2dd4bf;
  padding: 14px 16px;
  border-radius: 8px;
}

.example-en {
  margin: 0 0 6px;
  font-size: 17px;
  line-height: 1.65;
}

.hl-word {
  color: #5eead4;
  font-weight: 700;
  text-decoration: underline;
  text-underline-offset: 4px;
}

.example-src {
  font-size: 11px;
  color: var(--text-secondary);
}

.flip-prompt {
  display: flex;
  justify-content: center;
  padding: 16px 0;
}

.back-panel {
  border-top: 1px solid var(--border-subtle);
  padding-top: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.meaning-main {
  font-size: 19px;
  font-weight: 600;
  color: #f8fafc;
}

.poly-alert {
  background: rgba(244, 63, 94, 0.12);
  border: 1px solid rgba(244, 63, 94, 0.35);
  color: #fda4af;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 13px;
}

.detail-row {
  font-size: 13px;
  color: #cbd5e1;
  line-height: 1.6;
}

.rate-bar {
  margin-top: 10px;
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: center;
}

.root-block {
  padding: 12px;
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  margin-bottom: 10px;
}

.root-head {
  display: flex;
  justify-content: space-between;
  font-size: 14px;
}

.root-note {
  font-size: 12px;
  color: var(--text-secondary);
  margin: 6px 0 8px;
}

.root-words {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.search-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 0;
  border-bottom: 1px solid var(--border-subtle);
}
</style>
