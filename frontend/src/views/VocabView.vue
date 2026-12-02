<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useMessage } from 'naive-ui'
import {
  BookMarked,
  BookOpen,
  Check,
  Edit3,
  Eye,
  EyeOff,
  Flame,
  FolderTree,
  Library,
  Plus,
  Search,
  Sparkles,
  Undo2,
  Upload,
  Volume2,
  VolumeX
} from 'lucide-vue-next'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import { useEnglishTimerStore } from '@/stores/englishTimerStore'
import { useHotkeys } from '@/composables/useHotkeys'
import { speakEnglish } from '@/composables/useSpeech'
import NeuralReplayOverlay from '@/components/fsrs/NeuralReplayOverlay.vue'
import type {
  CardSnapshot,
  DictSearchResult,
  DictStats,
  DueQueueResponse,
  FsrsCardView,
  FsrsForecastDay,
  RootFamilySummary
} from '@/types'

const message = useMessage()
const agentStore = useAgentStore()
const englishTimer = useEnglishTimerStore()

const queue = ref<DueQueueResponse | null>(null)
const currentIndex = ref(0)
const flipped = ref(false)
const clozeBlindMode = ref(false)
const interleaved = ref(true)
const stubbornMode = ref(false)
const autoSpeak = ref(localStorage.getItem('boya_vocab_autospeak') === '1')
const exampleOffset = ref(0)
const undoStack = ref<
  { index: number; reviewLogId?: number | null; snapshot: CardSnapshot; pushedAgain: boolean }[]
>([])
const undoing = ref(false)

const showRootDrawer = ref(false)
const showSearchDrawer = ref(false)
const showImportModal = ref(false)
const showReplayOverlay = ref(false)
const cardsSinceReplay = ref(0)

// 当场编辑当前卡片批注弹窗 (M)
const showNoteEditModal = ref(false)
const noteEditSaving = ref(false)
const noteEditForm = ref({
  contextMeaning: '',
  polysemyWarning: '',
  rootBreakdown: '',
  memoryHook: '',
  collocationsText: ''
})

// 词典展开更多例句控制
const expandedDictWords = ref<Record<string, boolean>>({})

// V2.5: Built-in KaoYan Dictionary & Fast Word Capture
const showDictDrawer = ref(false)
const dictStats = ref<DictStats | null>(null)
const dictQuery = ref('')
const dictScope = ref<'ALL' | 'CORE' | 'MISSING'>('ALL')
const dictResults = ref<DictSearchResult[]>([])
const dictLoading = ref(false)
const importingBook = ref<string | null>(null)
const dictInputRef = ref<{ focus?: () => void } | null>(null)
let dictDebounceTimer: ReturnType<typeof setTimeout> | null = null

// Quick capture modal (both from current flashcard and from dictionary)
const showQuickCaptureModal = ref(false)
const captureWord = ref('')
const capturePhonetic = ref('')
const captureMeaning = ref('')
const capturePolysemy = ref('')
const captureRoot = ref('')
const captureHook = ref('')
const captureCollocationsText = ref('')
const captureExampleEn = ref('')
const captureExampleCn = ref('')
const captureExampleSource = ref('真题阅读亲遇')
const captureBringForward = ref(true)
const captureSaving = ref(false)
const captureAiLoading = ref(false)

const rootFamilies = ref<RootFamilySummary[]>([])
const searchKeyword = ref('')
const searchSuspendedOnly = ref(false)
const searchStubbornOnly = ref(false)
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

const activeExamplesList = computed(() => activeCard.value?.frontPayload.examples || [])

const activeExampleIndex = computed(() => {
  const len = activeExamplesList.value.length
  if (!len) return 0
  return ((activeCard.value?.reps || 0) + exampleOffset.value) % len
})

const activeExample = computed(() => {
  const examples = activeExamplesList.value
  if (!examples.length) return null
  return examples[activeExampleIndex.value]
})

const highlightedParts = computed(() => {
  const ex = activeExample.value
  if (!ex) return []
  const target = (ex.highlight || activeCard.value?.frontPayload.word || '').trim()
  if (!target) return [{ text: ex.en, isTarget: false }]
  const escaped = target.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  const exactReg = new RegExp(`(\\b${escaped}\\b)`, 'i')
  if (exactReg.test(ex.en)) {
    return ex.en.split(exactReg).map((part) => ({
      text: part,
      isTarget: part.toLowerCase() === target.toLowerCase()
    }))
  }
  // 兼容词库原形在例句中出现词形变化（如 -s/-es/-ed/-ing/-er/-ly）
  const stemLen = target.length >= 5 ? target.length - 1 : target.length
  const stem = target.slice(0, stemLen).replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  const stemReg = new RegExp(`(\\b${stem}[a-z]*\\b)`, 'i')
  if (stemReg.test(ex.en)) {
    return ex.en.split(stemReg).map((part, i) => ({
      text: part,
      isTarget: i % 2 === 1
    }))
  }
  return [{ text: ex.en, isTarget: false }]
})

const corePercent = computed(() => {
  if (!dictStats.value || !dictStats.value.coreTotal) return 0
  return Math.round((dictStats.value.coreImported / dictStats.value.coreTotal) * 100)
})

const fullPercent = computed(() => {
  if (!dictStats.value || !dictStats.value.fullTotal) return 0
  return Math.round((dictStats.value.fullImported / dictStats.value.fullTotal) * 100)
})

async function loadQueue(extraNew = 0) {
  queue.value = await api.getDueQueue('EN_VOCAB', interleaved.value, extraNew, stubbornMode.value)
  currentIndex.value = 0
  flipped.value = false
  exampleOffset.value = 0
  undoStack.value = []
  syncAgentFocus()
}

function toggleAutoSpeak() {
  autoSpeak.value = !autoSpeak.value
  localStorage.setItem('boya_vocab_autospeak', autoSpeak.value ? '1' : '0')
  message.info(autoSpeak.value ? '已开启新词自动发音' : '已关闭新词自动发音')
}

function toggleStubbornMode() {
  stubbornMode.value = !stubbornMode.value
  void loadQueue(0)
}

function cycleExample() {
  if (activeExamplesList.value.length <= 1) return
  exampleOffset.value++
}

watch(
  () => activeCard.value?.id,
  (newId) => {
    exampleOffset.value = 0
    if (newId && autoSpeak.value && !clozeBlindMode.value && activeCard.value?.frontPayload.word) {
      speakEnglish(activeCard.value.frontPayload.word)
    }
  }
)

async function loadDictStats() {
  dictStats.value = await api.getDictStats()
}

async function runDictLookup() {
  dictLoading.value = true
  try {
    dictResults.value = await api.lookupDict(dictQuery.value, dictScope.value, 30)
  } finally {
    dictLoading.value = false
  }
}

async function openDictCenter(prefillWord = '') {
  showDictDrawer.value = true
  if (prefillWord) {
    dictQuery.value = prefillWord
  }
  await Promise.all([loadDictStats(), runDictLookup()])
  await nextTick()
  dictInputRef.value?.focus?.()
}

watch([dictQuery, dictScope], () => {
  if (!showDictDrawer.value) return
  if (dictDebounceTimer) clearTimeout(dictDebounceTimer)
  dictDebounceTimer = setTimeout(() => {
    void runDictLookup()
  }, 160)
})

const miniDictQ = ref('')
const miniDictResults = ref<DictSearchResult[]>([])
const miniDictLoading = ref(false)
let miniDictTimer: ReturnType<typeof setTimeout> | null = null

async function runMiniDictLookup() {
  miniDictLoading.value = true
  try {
    miniDictResults.value = await api.lookupDict(miniDictQ.value.trim(), 'ALL', 10)
  } finally {
    miniDictLoading.value = false
  }
}

async function quickAddMiniDict(item: DictSearchResult) {
  await api.addDictWord({ word: item.entry.word, bringForward: false })
  item.inQueue = true
  message.success(`「${item.entry.word}」已加入 FSRS 词汇队列`)
  await loadDictStats()
  if (!activeCard.value) {
    await loadQueue(0)
  }
}

watch(
  miniDictQ,
  () => {
    if (miniDictTimer) clearTimeout(miniDictTimer)
    miniDictTimer = setTimeout(() => {
      void runMiniDictLookup()
    }, miniDictQ.value ? 160 : 0)
  },
  { immediate: true }
)

const queueTotalCount = computed(() => queue.value?.cards.length || 0)
const queueProgressPct = computed(() => {
  if (!queueTotalCount.value) return 100
  const done = activeCard.value ? currentIndex.value : queueTotalCount.value
  return Math.round((done / queueTotalCount.value) * 100)
})

const forecastDays = ref<FsrsForecastDay[]>([])
const forecastMax = computed(() => Math.max(10, ...forecastDays.value.map((d) => d.count)))

async function loadForecast() {
  forecastDays.value = await api.getFsrsForecast('EN_VOCAB', 7).catch(() => [])
}

function selectQueueCard(idx: number) {
  if (!queue.value || idx < 0 || idx >= queue.value.cards.length) return
  currentIndex.value = idx
  flipped.value = false
  exampleOffset.value = 0
  syncAgentFocus()
}

async function importWordBook(book: 'CORE' | 'FULL', limit: number) {
  const key = `${book}-${limit}`
  importingBook.value = key
  try {
    const res = await api.importDictBook(book, limit, true)
    const label = book === 'CORE' ? '考研必考核心词库' : '考研大纲全词库'
    message.success(
      `${label}已写入：新增 ${res.created} 词，增量融合 ${res.merged} 词（该词书还剩 ${res.remainingNew} 词未入库）`
    )
    await Promise.all([loadDictStats(), runDictLookup(), loadQueue()])
  } catch (e) {
    message.error('词书导入失败：' + (e as Error).message)
  } finally {
    importingBook.value = null
  }
}

async function quickAddFromDict(item: DictSearchResult) {
  const res = await api.addDictWord({
    word: item.entry.word,
    bringForward: false
  })
  message.success(
    res.action === 'CREATED'
      ? `已将「${res.word}」加入 FSRS 新词队列`
      : `已同步补充「${res.word}」例句与释义（保留原记忆进度）`
  )
  await Promise.all([loadDictStats(), runDictLookup(), loadQueue()])
}

function openQuickCapture(preset?: {
  word?: string
  phonetic?: string
  contextMeaning?: string
  memoryHook?: string
  collocations?: string[]
  exampleEn?: string
  exampleCn?: string
}) {
  captureWord.value = preset?.word || dictQuery.value.trim() || ''
  capturePhonetic.value = preset?.phonetic || ''
  captureMeaning.value = preset?.contextMeaning || ''
  capturePolysemy.value = ''
  captureRoot.value = ''
  captureHook.value = preset?.memoryHook || ''
  captureCollocationsText.value = (preset?.collocations || []).join('\n')
  captureExampleEn.value = preset?.exampleEn || ''
  captureExampleCn.value = preset?.exampleCn || ''
  captureExampleSource.value = '真题阅读亲遇'
  captureBringForward.value = true
  showQuickCaptureModal.value = true
}

function openCaptureForCurrentCard() {
  if (!activeCard.value) return
  openQuickCapture({
    word: activeCard.value.frontPayload.word || '',
    phonetic: activeCard.value.frontPayload.phonetic || '',
    contextMeaning: '',
    exampleEn: '',
    exampleCn: ''
  })
}

async function autoFillWithAiOrDict() {
  const w = captureWord.value.trim()
  if (!w) {
    message.warning('请先输入英文单词')
    return
  }
  captureAiLoading.value = true
  try {
    const draft = await api.draftUnknownWord(w, captureExampleEn.value.trim(), agentStore.localApiKey)
    if (!capturePhonetic.value && draft.phonetic) capturePhonetic.value = draft.phonetic
    if (!captureMeaning.value && draft.contextMeaning) captureMeaning.value = draft.contextMeaning
    if (!capturePolysemy.value && draft.polysemyWarning) capturePolysemy.value = draft.polysemyWarning
    if (!captureRoot.value && draft.rootBreakdown) captureRoot.value = draft.rootBreakdown
    if (!captureHook.value && draft.memoryHook) captureHook.value = draft.memoryHook
    if (!captureCollocationsText.value && draft.collocations?.length) {
      captureCollocationsText.value = draft.collocations.join('\n')
    }
    if (!captureExampleEn.value && draft.exampleEn) captureExampleEn.value = draft.exampleEn
    if (!captureExampleCn.value && draft.exampleCn) captureExampleCn.value = draft.exampleCn

    const engineLabel =
      draft.sourceEngine === 'AI_LLM'
        ? 'BoyaAgent 大模型智能拆解'
        : draft.sourceEngine === 'FREE_DICT_API'
          ? '在线开放词典'
          : draft.sourceEngine === 'LOCAL_DICT'
            ? '内置考研大纲词典'
            : '手动草稿'
    message.success(`已通过「${engineLabel}」自动补全字段`)
  } catch (e) {
    message.error('自动查词失败：' + (e as Error).message)
  } finally {
    captureAiLoading.value = false
  }
}

async function submitQuickCapture() {
  if (!captureWord.value.trim()) {
    message.warning('请输入英文单词')
    return
  }
  captureSaving.value = true
  try {
    const cols = captureCollocationsText.value
      .split(/\r?\n|[,，;；]/)
      .map((s) => s.trim())
      .filter(Boolean)
    const res = await api.addDictWord({
      word: captureWord.value.trim(),
      phonetic: capturePhonetic.value.trim(),
      contextMeaning: captureMeaning.value.trim(),
      polysemyWarning: capturePolysemy.value.trim(),
      rootBreakdown: captureRoot.value.trim(),
      memoryHook: captureHook.value.trim(),
      collocations: cols,
      customExampleEn: captureExampleEn.value.trim(),
      customExampleCn: captureExampleCn.value.trim(),
      customExampleSource: captureExampleSource.value.trim(),
      priority: 14,
      bringForward: captureBringForward.value
    })
    showQuickCaptureModal.value = false
    message.success(
      res.action === 'CREATED'
        ? `「${res.word}」已制卡并优先排入 FSRS 队列`
        : `已将新真题例句置顶追加到「${res.word}」记忆卡`
    )
    await Promise.all([loadQueue(), showDictDrawer.value ? runDictLookup() : Promise.resolve(), loadDictStats()])
  } catch (e) {
    message.error('保存失败：' + (e as Error).message)
  } finally {
    captureSaving.value = false
  }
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
  const reviewedIdx = currentIndex.value
  const res = await api.reviewCard(activeCard.value.id, rating, interleaved.value)
  const pushedAgain = rating === 1
  if (pushedAgain) {
    // Again: 重排到当前队列末尾以便立刻再巩固一次
    queue.value?.cards.push(res.card)
  }
  if (res.previousSnapshot) {
    undoStack.value.push({
      index: reviewedIdx,
      reviewLogId: res.reviewLogId,
      snapshot: res.previousSnapshot,
      pushedAgain
    })
  }
  if (queue.value) {
    queue.value.reviewedToday = (queue.value.reviewedToday || 0) + 1
  }
  currentIndex.value++
  flipped.value = false
  cardsSinceReplay.value++
  syncAgentFocus()
  void loadForecast()

  if (cardsSinceReplay.value >= 10) {
    cardsSinceReplay.value = 0
    showReplayOverlay.value = true
  }
}

async function undoLastReview() {
  if (undoing.value || undoStack.value.length === 0) return
  const entry = undoStack.value.pop()!
  undoing.value = true
  try {
    const restored = await api.undoReviewCard(entry.reviewLogId, entry.snapshot)
    if (queue.value) {
      if (entry.pushedAgain && queue.value.cards.length > entry.index + 1) {
        queue.value.cards.pop()
      }
      queue.value.cards[entry.index] = restored
      queue.value.reviewedToday = Math.max(0, (queue.value.reviewedToday || 1) - 1)
    }
    currentIndex.value = entry.index
    flipped.value = false
    syncAgentFocus()
    void loadForecast()
    message.info(`已撤回「${restored.frontPayload.word}」刚才的评分`)
  } catch (e) {
    message.error('撤回失败：' + (e as Error).message)
  } finally {
    undoing.value = false
  }
}

function openNoteEditModal() {
  if (!activeCard.value) return
  noteEditForm.value = {
    contextMeaning: activeCard.value.backPayload.contextMeaning || '',
    polysemyWarning: activeCard.value.backPayload.polysemyWarning || '',
    rootBreakdown: activeCard.value.backPayload.rootBreakdown || '',
    memoryHook: activeCard.value.backPayload.memoryHook || '',
    collocationsText: (activeCard.value.backPayload.collocations || []).join('\n')
  }
  showNoteEditModal.value = true
}

async function submitNoteEdit() {
  if (!activeCard.value) return
  noteEditSaving.value = true
  try {
    const cols = noteEditForm.value.collocationsText
      .split(/\r?\n|[,，;；]/)
      .map((s) => s.trim())
      .filter(Boolean)
    const updated = await api.updateCardNote(activeCard.value.id, {
      contextMeaning: noteEditForm.value.contextMeaning,
      polysemyWarning: noteEditForm.value.polysemyWarning,
      rootBreakdown: noteEditForm.value.rootBreakdown,
      memoryHook: noteEditForm.value.memoryHook,
      collocations: cols
    })
    if (queue.value) {
      queue.value.cards[currentIndex.value] = updated
    }
    showNoteEditModal.value = false
    syncAgentFocus()
    message.success('词卡批注已更新')
  } catch (e) {
    message.error('保存批注失败：' + (e as Error).message)
  } finally {
    noteEditSaving.value = false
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
  void loadDictStats()
}

async function openRootDrawer() {
  showRootDrawer.value = true
  if (rootFamilies.value.length === 0) {
    rootFamilies.value = await api.listRoots()
  }
}

async function runSearch() {
  searchResults.value = await api.searchCards(
    'EN_VOCAB',
    searchKeyword.value,
    searchSuspendedOnly.value,
    searchStubbornOnly.value
  )
}

async function bringCardForward(card: FsrsCardView) {
  await api.updateCardNote(card.id, { bringForward: true })
  message.success(`已将「${card.frontPayload.word}」提至今日待复习队列`)
  await Promise.all([runSearch(), loadQueue(0), loadDictStats()])
}

async function toggleSuspendInSearch(card: FsrsCardView) {
  await api.toggleSuspend(card.id, !card.suspended)
  await Promise.all([runSearch(), loadQueue(0), loadDictStats()])
}

async function submitImport() {
  try {
    const items = JSON.parse(importJsonText.value)
    if (!Array.isArray(items)) throw new Error('顶层必须是 JSON 数组')
    const res = await api.importVocabPack(items)
    showImportModal.value = false
    message.success(`导入成功：新增 ${res.created} 词，合并新例句 ${res.merged} 词`)
    await Promise.all([loadQueue(), loadDictStats()])
  } catch (e) {
    message.error('JSON 格式或导入失败：' + (e as Error).message)
  }
}

useHotkeys((e) => {
  if (e.key === 'Escape') {
    showImportModal.value = false
    showSearchDrawer.value = false
    showRootDrawer.value = false
    showDictDrawer.value = false
    showQuickCaptureModal.value = false
    showNoteEditModal.value = false
    return
  }
  if (
    showImportModal.value ||
    showSearchDrawer.value ||
    showReplayOverlay.value ||
    showDictDrawer.value ||
    showQuickCaptureModal.value ||
    showNoteEditModal.value
  ) {
    return
  }
  englishTimer.markActivity()
  if (e.key === '/' || e.key === 'd' || e.key === 'D') {
    e.preventDefault()
    void openDictCenter()
    return
  }
  if (e.key === 'z' || e.key === 'Z') {
    e.preventDefault()
    void undoLastReview()
    return
  }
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
  } else if (e.key === 'm' || e.key === 'M') {
    e.preventDefault()
    openNoteEditModal()
  } else if (e.key === 's' || e.key === 'S') {
    void suspendCurrent()
  }
})

onMounted(async () => {
  await Promise.all([loadQueue(), loadDictStats(), loadForecast(), englishTimer.startTracking()])
})

onUnmounted(() => {
  if (dictDebounceTimer) clearTimeout(dictDebounceTimer)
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
        <span class="boya-mono tb-stat" v-if="dictStats">
          核心词库 {{ dictStats.coreImported }}/{{ dictStats.coreTotal }}
        </span>
        <span class="boya-mono tb-stat">目标留存 {{ Math.round(queue.targetRetention * 100) }}%</span>
      </div>

      <div class="tb-right">
        <n-button size="small" type="primary" @click="openDictCenter()">
          <template #icon><Library :size="14" /></template>
          词书与查词 (D)
        </n-button>
        <n-button size="small" secondary @click="openQuickCapture()">
          <template #icon><Plus :size="14" /></template>
          生词制卡
        </n-button>
        <n-button
          size="small"
          :type="stubbornMode ? 'error' : 'default'"
          :secondary="!stubbornMode"
          @click="toggleStubbornMode"
        >
          <template #icon><Flame :size="14" /></template>
          {{ stubbornMode ? '顽固词专刷中' : '顽固突击' }}
        </n-button>
        <n-button size="small" secondary @click="toggleAutoSpeak" :title="autoSpeak ? '切卡自动发音已开' : '切卡自动发音已关'">
          <template #icon>
            <Volume2 v-if="autoSpeak" :size="14" color="#5eead4" />
            <VolumeX v-else :size="14" />
          </template>
          {{ autoSpeak ? '自动读：开' : '自动读：关' }}
        </n-button>
        <n-button size="small" secondary @click="clozeBlindMode = !clozeBlindMode">
          <template #icon>
            <EyeOff v-if="clozeBlindMode" :size="14" />
            <Eye v-else :size="14" />
          </template>
          {{ clozeBlindMode ? '盲测：开' : '盲测：关' }}
        </n-button>
        <n-button size="small" secondary @click="interleaved = !interleaved; loadQueue(0)">
          交错：{{ interleaved ? '开' : '关' }}
        </n-button>
        <n-button size="small" secondary @click="openRootDrawer">
          <template #icon><FolderTree :size="14" /></template>
          词根树
        </n-button>
        <n-button size="small" secondary @click="showSearchDrawer = true; runSearch()">
          <template #icon><Search :size="14" /></template>
          卡池检索
        </n-button>
        <n-button size="small" quaternary @click="showImportModal = true">
          <template #icon><Upload :size="14" /></template>
          JSON
        </n-button>
      </div>
    </div>

    <!-- 全屏零浪费双栏词汇工作台 -->
    <div class="vocab-workspace">
      <div class="vocab-main-stage">
        <div v-if="!activeCard" class="boya-card empty-stage">
          <BookOpen :size="40" color="#2dd4bf" />
          <h3>{{ stubbornMode ? '顽固词突击队列已清零！' : '今日英语词汇 FSRS 队列已清零！' }}</h3>
          <p v-if="stubbornMode">最近遗忘过的顽固词汇已全部过完一遍，保持手感。</p>
          <p v-else-if="queue && queue.newTotal === 0 && dictStats">
            当前新词池已空（已入库核心词 {{ dictStats.coreImported }}/{{ dictStats.coreTotal }}），可以去词书中心再批导入一批新词。
          </p>
          <p v-else>高留存不是靠死熬时长，而是精准清零当天记忆临界点。</p>
          <div style="display: flex; gap: 10px; margin-top: 6px; flex-wrap: wrap; justify-content: center">
            <n-button v-if="stubbornMode" type="primary" @click="toggleStubbornMode">返回常规 FSRS 队列</n-button>
            <n-button v-else-if="queue && queue.newTotal > 0" type="primary" @click="loadQueue(10)">
              状态不错，加学 +10 新词
            </n-button>
            <n-button v-if="undoStack.length > 0" secondary @click="undoLastReview">
              <template #icon><Undo2 :size="14" /></template>
              撤回上一张 (Z)
            </n-button>
            <n-button secondary @click="openDictCenter()">打开考研词书中心</n-button>
            <n-button quaternary @click="loadQueue(0)">重新检查队列</n-button>
          </div>
        </div>

        <div v-else class="boya-card flashcard">
          <div class="fc-top">
            <div class="fc-meta">
              <div style="display: flex; gap: 6px; align-items: center; flex-wrap: wrap">
                <n-tag size="tiny" :bordered="false" type="info">{{ activeCard.subjectTag }}</n-tag>
                <n-tag v-if="activeCard.rootFamily" size="tiny" :bordered="false" type="success">
                  词根：{{ activeCard.rootFamily.rootText }}
                </n-tag>
                <n-tag v-if="activeCard.lapses >= 2" size="tiny" type="error">顽固词 · 遗忘{{ activeCard.lapses }}次</n-tag>
              </div>
              <div style="display: flex; gap: 4px; align-items: center; flex-wrap: wrap">
                <button
                  class="boya-mono ex-cycle-btn"
                  :title="activeExamplesList.length > 1 ? '点击切换下一句例句' : '当前仅此 1 句例句'"
                  @click="cycleExample"
                >
                  进度 {{ currentIndex + 1 }}/{{ queue?.cards.length }} · 例句 #{{ activeExampleIndex + 1 }}/{{ Math.max(1, activeExamplesList.length) }}
                </button>
                <n-button
                  v-if="undoStack.length > 0"
                  size="tiny"
                  quaternary
                  :loading="undoing"
                  title="撤回上一张评分 (Z)"
                  @click="undoLastReview"
                >
                  <template #icon><Undo2 :size="13" /></template>
                  撤回
                </n-button>
                <n-button size="tiny" quaternary title="修改释义 / 熟词僻义 / 记忆钩子 (M)" @click="openNoteEditModal">
                  <template #icon><Edit3 :size="13" /></template>
                  批注
                </n-button>
                <n-button size="tiny" quaternary @click="openCaptureForCurrentCard">
                  <template #icon><Plus :size="13" /></template>
                  贴真题句
                </n-button>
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

            <div class="fsrs-dsr-bar boya-mono">
              <span class="dsr-pill state">{{ activeCard.state }}</span>
              <span>S 记忆稳定度 <b>{{ (activeCard.stability ?? 0).toFixed(1) }}d</b></span>
              <span>D 难度系数 <b>{{ (activeCard.difficulty ?? 0).toFixed(1) }}</b></span>
              <span>已复习 <b>{{ activeCard.reps }}</b></span>
              <span>遗忘 <b>{{ activeCard.lapses }}</b></span>
            </div>
          </div>

          <div class="fc-body">
            <div class="word-hero">
              <span class="word-text">{{ clozeBlindMode && !flipped ? '________' : activeCard.frontPayload.word }}</span>
              <span class="phonetic boya-mono">{{ activeCard.frontPayload.phonetic }}</span>
              <n-button circle size="small" quaternary @click="speakEnglish(activeCard.frontPayload.word || '')">
                <template #icon><Volume2 :size="18" /></template>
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
              <p v-if="flipped && activeExample.cn" class="example-cn">{{ activeExample.cn }}</p>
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
                <n-tag v-for="c in activeCard.backPayload.collocations" :key="c" size="tiny" style="margin: 2px 6px 2px 0">
                  {{ c }}
                </n-tag>
              </div>
              <div class="detail-row" v-if="activeCard.backPayload.relWords?.length">
                <b>同根派生：</b>
                <n-tag
                  v-for="rw in activeCard.backPayload.relWords"
                  :key="rw.word + rw.pos"
                  size="tiny"
                  type="info"
                  :bordered="false"
                  style="margin: 2px 6px 2px 0; cursor: pointer"
                  @click="openDictCenter(rw.word)"
                >
                  {{ rw.pos ? rw.pos + '. ' : '' }}{{ rw.word }} · {{ rw.cn }}
                </n-tag>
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
          </div>

          <div class="hotkey-legend boya-mono">
            <span><b>Space</b> 翻面</span>
            <span><b>1-4</b> 评分</span>
            <span><b>Enter</b> 良好</span>
            <span><b>Z</b> 撤回</span>
            <span><b>M</b> 批注</span>
            <span><b>R</b> 读词</span>
            <span><b>E</b> 读例句</span>
            <span><b>D / /</b> 查词典</span>
            <span><b>B</b> 盲测</span>
            <span><b>T</b> 词根树</span>
            <span><b>S</b> 挂起</span>
          </div>
        </div>
      </div>

      <!-- 右侧常驻双卡片边栏：队列雷达 + 随手秒查词典 -->
      <aside class="vocab-aside">
        <div class="boya-card queue-radar">
          <div class="aside-head">
            <span class="aside-title">本轮队列雷达</span>
            <span class="boya-mono aside-count">
              {{ activeCard ? currentIndex + 1 : queueTotalCount }} / {{ queueTotalCount }}
            </span>
          </div>
          <n-progress
            type="line"
            :percentage="queueProgressPct"
            :show-indicator="false"
            color="#2dd4bf"
            rail-color="rgba(148, 163, 184, 0.14)"
            :height="5"
            style="margin: 8px 0 8px"
          />

          <div v-if="forecastDays.length" class="forecast-strip" title="未来 7 天 FSRS 到期负荷预测">
            <div class="fc-head">
              <span>未来 7 日负荷</span>
              <span class="boya-mono" style="color: #94a3b8">
                明日 {{ forecastDays[1]?.count ?? 0 }} · 峰值 {{ Math.max(...forecastDays.map((d) => d.count)) }}
              </span>
            </div>
            <div class="fc-bars">
              <div
                v-for="d in forecastDays"
                :key="d.date"
                class="fc-col"
                :title="`${d.date}（${d.label}）：预计到期 ${d.count} 张`"
              >
                <span class="fc-cnt boya-mono">{{ d.count }}</span>
                <div class="fc-track">
                  <div
                    class="fc-bar"
                    :class="{ warn: d.count >= 60 && d.count < 100, hot: d.count >= 100 }"
                    :style="{ height: `${Math.max(8, Math.round((d.count / forecastMax) * 100))}%` }"
                  />
                </div>
                <span class="fc-lbl boya-mono">{{ d.label }}</span>
              </div>
            </div>
          </div>

          <div v-if="!queue?.cards.length" class="aside-empty">队列已清零</div>
          <div v-else class="qr-list">
            <button
              v-for="(item, idx) in queue.cards"
              :key="item.id"
              type="button"
              class="qr-item"
              :class="{
                active: idx === currentIndex && !!activeCard,
                done: idx < currentIndex || !activeCard
              }"
              @click="selectQueueCard(idx)"
            >
              <span class="qr-idx boya-mono">{{ idx + 1 }}</span>
              <span class="qr-word">{{ item.frontPayload.word }}</span>
              <span class="qr-meta">
                <n-tag v-if="item.lapses >= 2" size="tiny" type="error" :bordered="false">忘{{ item.lapses }}</n-tag>
                <span class="boya-mono qr-state">
                  {{ idx < currentIndex || !activeCard ? '已过' : idx === currentIndex ? '当前' : item.state }}
                </span>
              </span>
            </button>
          </div>
        </div>

        <div class="boya-card mini-dict">
          <div class="aside-head">
            <span class="aside-title">随手秒查 · 4,698 词典</span>
            <n-button size="tiny" quaternary type="primary" @click="openDictCenter(miniDictQ)">
              完整词库
            </n-button>
          </div>
          <n-input
            v-model:value="miniDictQ"
            size="small"
            clearable
            placeholder="输入英文或中文释义..."
            style="margin: 8px 0"
            @keydown.enter="runMiniDictLookup"
          >
            <template #prefix><Search :size="13" /></template>
          </n-input>
          <n-spin :show="miniDictLoading" class="md-spin">
            <div v-if="miniDictResults.length === 0" class="aside-empty">
              未找到匹配词条，可点右上角去定制制卡
            </div>
            <div v-else class="md-list">
              <div v-for="entry in miniDictResults" :key="entry.entry.word" class="md-item">
                <div class="md-row-top">
                  <div class="md-word-wrap">
                    <b class="md-word">{{ entry.entry.word }}</b>
                    <span class="boya-mono md-ph">{{ entry.entry.phonetic }}</span>
                    <n-button circle size="tiny" quaternary @click="speakEnglish(entry.entry.word)">
                      <template #icon><Volume2 :size="12" /></template>
                    </n-button>
                  </div>
                  <n-button
                    v-if="!entry.inQueue"
                    size="tiny"
                    type="primary"
                    secondary
                    @click="quickAddMiniDict(entry)"
                  >
                    + 入队
                  </n-button>
                  <n-tag v-else size="tiny" type="success" :bordered="false">队列中</n-tag>
                </div>
                <div class="md-meaning">{{ entry.entry.contextMeaning }}</div>
              </div>
            </div>
          </n-spin>
        </div>
      </aside>
    </div>

    <!-- V2.5: 考研词书与极速查词中心抽屉 -->
    <n-drawer v-model:show="showDictDrawer" :width="680" placement="right">
      <n-drawer-content title="考研英语一 · 词书库与极速查词中心" closable>
        <!-- 两本内置开源考研词书 -->
        <div class="dict-books-grid" v-if="dictStats">
          <div class="dict-book-card">
            <div class="db-head">
              <div style="display: flex; align-items: center; gap: 6px">
                <BookMarked :size="16" color="#2dd4bf" />
                <b>考研必考核心词库</b>
              </div>
              <span class="boya-mono db-count">{{ dictStats.coreImported }} / {{ dictStats.coreTotal }}</span>
            </div>
            <p class="db-desc">精选高频核心词 · 默认优先排入每日新词池（含音标、真题级双语例句、记忆口诀与同根词）。</p>
            <n-progress
              type="line"
              :percentage="corePercent"
              :show-indicator="false"
              color="#2dd4bf"
              rail-color="#1e293b"
              :height="6"
              style="margin: 8px 0 10px"
            />
            <div class="db-actions">
              <n-button
                size="tiny"
                type="primary"
                secondary
                :loading="importingBook === 'CORE-100'"
                @click="importWordBook('CORE', 100)"
              >
                +100 词
              </n-button>
              <n-button
                size="tiny"
                type="primary"
                secondary
                :loading="importingBook === 'CORE-300'"
                @click="importWordBook('CORE', 300)"
              >
                +300 词
              </n-button>
              <n-button
                size="tiny"
                type="primary"
                :loading="importingBook === 'CORE-0'"
                @click="importWordBook('CORE', 0)"
              >
                全部导入核心词
              </n-button>
            </div>
          </div>

          <div class="dict-book-card">
            <div class="db-head">
              <div style="display: flex; align-items: center; gap: 6px">
                <Library :size="16" color="#38bdf8" />
                <b>考研大纲完整词典</b>
              </div>
              <span class="boya-mono db-count">{{ dictStats.fullImported }} / {{ dictStats.fullTotal }}</span>
            </div>
            <p class="db-desc">完整 4,698 考研大纲词（已合并去重），推荐日常当作本地离线词典随手查、遇生词单点入队，也可整批补齐。</p>
            <n-progress
              type="line"
              :percentage="fullPercent"
              :show-indicator="false"
              color="#38bdf8"
              rail-color="#1e293b"
              :height="6"
              style="margin: 8px 0 10px"
            />
            <div class="db-actions">
              <n-button
                size="tiny"
                type="info"
                secondary
                :loading="importingBook === 'FULL-200'"
                @click="importWordBook('FULL', 200)"
              >
                +200 词
              </n-button>
              <n-button
                size="tiny"
                secondary
                :loading="importingBook === 'FULL-0'"
                @click="importWordBook('FULL', 0)"
              >
                全量补齐 4698 词
              </n-button>
            </div>
          </div>
        </div>

        <!-- 极速本地/AI 查词条 -->
        <div class="dict-search-bar">
          <n-input
            ref="dictInputRef"
            v-model:value="dictQuery"
            clearable
            placeholder="输入英文单词或中文释义，秒查内置 4698 考研词库..."
            @keydown.enter="runDictLookup"
          >
            <template #prefix><Search :size="14" /></template>
          </n-input>
          <n-radio-group v-model:value="dictScope" size="small" style="flex-shrink: 0">
            <n-radio-button value="ALL">全库</n-radio-button>
            <n-radio-button value="CORE">仅核心</n-radio-button>
            <n-radio-button value="MISSING">未入队列</n-radio-button>
          </n-radio-group>
        </div>

        <!-- 找不到或想定制超纲生词 -->
        <div class="dict-custom-cta">
          <span style="font-size: 12px; color: var(--text-secondary)">
            遇到超纲生词、熟词僻义，或想贴入刚读到的英一真题句子？
          </span>
          <n-button size="tiny" type="primary" secondary @click="openQuickCapture()">
            <template #icon><Sparkles :size="12" /></template>
            定制制卡 {{ dictQuery.trim() ? `「${dictQuery.trim()}」` : '' }}
          </n-button>
        </div>

        <n-spin :show="dictLoading">
          <div v-if="dictResults.length === 0" class="dict-empty">
            <p>内置 4,698 考研词典未命中「{{ dictQuery }}」</p>
            <n-button type="primary" size="small" @click="openQuickCapture()">
              调用 AI / 开放词典为「{{ dictQuery }}」一键制卡
            </n-button>
          </div>

          <div v-else class="dict-result-list">
            <div v-for="item in dictResults" :key="item.entry.word" class="dict-item">
              <div class="di-top">
                <div class="di-word-line">
                  <b class="di-word">{{ item.entry.word }}</b>
                  <span class="boya-mono di-phonetic">{{ item.entry.phonetic }}</span>
                  <n-button circle size="tiny" quaternary @click="speakEnglish(item.entry.word)">
                    <template #icon><Volume2 :size="13" /></template>
                  </n-button>
                  <n-tag v-if="item.entry.isCore" size="tiny" type="success" :bordered="false">核心</n-tag>
                  <n-tag v-if="item.inQueue" size="tiny" type="info" :bordered="false">
                    {{ item.suspended ? '已挂起' : `队列中 · ${item.cardState}` }}
                  </n-tag>
                </div>
                <div class="di-actions">
                  <n-button
                    size="tiny"
                    quaternary
                    @click="openQuickCapture({
                      word: item.entry.word,
                      phonetic: item.entry.phonetic,
                      contextMeaning: item.entry.contextMeaning,
                      memoryHook: item.entry.memoryHook,
                      collocations: item.entry.collocations
                    })"
                  >
                    + 贴真题句
                  </n-button>
                  <n-button
                    v-if="!item.inQueue"
                    size="tiny"
                    type="primary"
                    secondary
                    @click="quickAddFromDict(item)"
                  >
                    <template #icon><Plus :size="12" /></template>
                    加入 FSRS
                  </n-button>
                  <n-tag v-else size="tiny" type="success">
                    <template #icon><Check :size="12" /></template>
                    已收录
                  </n-tag>
                </div>
              </div>

              <div class="di-meaning">{{ item.entry.contextMeaning }}</div>
              <div v-if="item.entry.memoryHook" class="di-hook">💡 {{ item.entry.memoryHook }}</div>
              <div v-if="item.entry.examples?.length" class="di-example">
                <div>
                  <span>{{ item.entry.examples[0].en }}</span>
                  <span v-if="item.entry.examples[0].cn" class="di-ex-cn"> — {{ item.entry.examples[0].cn }}</span>
                </div>
                <template v-if="expandedDictWords[item.entry.word]">
                  <div
                    v-for="(ex, ei) in item.entry.examples.slice(1)"
                    :key="ei"
                    style="margin-top: 4px; padding-top: 4px; border-top: 1px dashed rgba(148,163,184,0.12)"
                  >
                    <span>{{ ex.en }}</span>
                    <span v-if="ex.cn" class="di-ex-cn"> — {{ ex.cn }}</span>
                  </div>
                </template>
                <div
                  v-if="item.entry.examples.length > 1 || item.entry.relWords?.length"
                  style="display: flex; gap: 8px; align-items: center; margin-top: 5px; flex-wrap: wrap"
                >
                  <button
                    v-if="item.entry.examples.length > 1"
                    class="di-expand-btn"
                    @click="expandedDictWords[item.entry.word] = !expandedDictWords[item.entry.word]"
                  >
                    {{ expandedDictWords[item.entry.word] ? '收起例句' : `展开全部 ${item.entry.examples.length} 句例句` }}
                  </button>
                  <n-tag
                    v-for="rw in (item.entry.relWords || []).slice(0, 4)"
                    :key="rw.word + rw.pos"
                    size="tiny"
                    :bordered="false"
                    style="cursor: pointer"
                    @click="dictQuery = rw.word; runDictLookup()"
                  >
                    {{ rw.pos ? rw.pos + '. ' : '' }}{{ rw.word }}
                  </n-tag>
                </div>
              </div>
            </div>
          </div>
        </n-spin>
      </n-drawer-content>
    </n-drawer>

    <!-- 真题顺手生词 / 熟词僻义 / 超纲词 定制制卡弹窗 -->
    <n-modal v-model:show="showQuickCaptureModal" preset="card" title="真题生词与定制记忆卡" style="width: 600px">
      <div class="capture-form">
        <div class="cf-row">
          <n-input v-model:value="captureWord" placeholder="英文单词，如 subscribe" style="flex: 1" />
          <n-input v-model:value="capturePhonetic" placeholder="音标（可选）" style="width: 150px" />
          <n-button type="primary" secondary :loading="captureAiLoading" @click="autoFillWithAiOrDict">
            <template #icon><Sparkles :size="14" /></template>
            智能补全字段
          </n-button>
        </div>

        <n-input
          v-model:value="captureExampleEn"
          type="textarea"
          :autosize="{ minRows: 2, maxRows: 4 }"
          placeholder="（强烈推荐）粘贴你刚读到的英文真题原句，将置顶作为下一轮复习语境"
        />

        <div class="cf-row">
          <n-input v-model:value="captureExampleCn" placeholder="原句中文理解（仅翻面显示）" style="flex: 1" />
          <n-input v-model:value="captureExampleSource" placeholder="出处如 2023 Text 2" style="width: 170px" />
        </div>

        <n-input v-model:value="captureMeaning" placeholder="核心语境释义（如：赞同；怀有想法）" />
        <n-input v-model:value="capturePolysemy" placeholder="熟词僻义警戒（没有可留空）" />

        <div class="cf-row">
          <n-input v-model:value="captureRoot" placeholder="词根拆解（可选）" style="flex: 1" />
          <n-input v-model:value="captureHook" placeholder="记忆钩子（可选）" style="flex: 1" />
        </div>

        <n-input
          v-model:value="captureCollocationsText"
          placeholder="高频搭配（多个用逗号或换行分隔）"
        />

        <div style="display: flex; align-items: center; justify-content: space-between">
          <n-checkbox v-model:checked="captureBringForward">
            若词卡已在库中，也立刻提至待复习队列优先复习
          </n-checkbox>
          <span style="font-size: 11px; color: var(--text-secondary)">保留既有 FSRS 复习曲线</span>
        </div>
      </div>

      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showQuickCaptureModal = false">取消</n-button>
          <n-button type="primary" :loading="captureSaving" @click="submitQuickCapture">
            写入 / 合并进 FSRS
          </n-button>
        </div>
      </template>
    </n-modal>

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
    <n-drawer v-model:show="showSearchDrawer" :width="520" placement="right">
      <n-drawer-content title="已入队词卡检索与管理" closable>
        <div style="display: flex; gap: 8px; margin-bottom: 12px; align-items: center; flex-wrap: wrap">
          <n-input v-model:value="searchKeyword" placeholder="搜索队列中的单词或释义" style="flex: 1; min-width: 160px" @keydown.enter="runSearch" />
          <n-checkbox v-model:checked="searchStubbornOnly" style="white-space: nowrap" @update:checked="runSearch">
            顽固词
          </n-checkbox>
          <n-checkbox v-model:checked="searchSuspendedOnly" style="white-space: nowrap" @update:checked="runSearch">
            已挂起
          </n-checkbox>
          <n-button type="primary" size="small" @click="runSearch">搜</n-button>
        </div>
        <div v-for="c in searchResults" :key="c.id" class="search-row">
          <div style="flex: 1; min-width: 0; padding-right: 8px">
            <div style="display: flex; align-items: center; gap: 6px; flex-wrap: wrap">
              <b>{{ c.frontPayload.word }}</b>
              <n-tag size="tiny" :bordered="false">{{ c.state }}</n-tag>
              <n-tag v-if="c.lapses >= 1" size="tiny" type="error" :bordered="false">忘{{ c.lapses }}次</n-tag>
            </div>
            <div style="font-size: 12px; color: var(--text-secondary); margin-top: 2px">
              {{ c.backPayload.contextMeaning }}
            </div>
          </div>
          <div style="display: flex; gap: 6px; flex-shrink: 0">
            <n-button size="tiny" secondary type="primary" @click="bringCardForward(c)">
              提前重刷
            </n-button>
            <n-button size="tiny" :type="c.suspended ? 'primary' : 'default'" @click="toggleSuspendInSearch(c)">
              {{ c.suspended ? '恢复队列' : '挂起' }}
            </n-button>
          </div>
        </div>
      </n-drawer-content>
    </n-drawer>

    <!-- 当场修改当前卡片批注弹窗 (M) -->
    <n-modal v-model:show="showNoteEditModal" preset="card" :title="`编辑记忆批注 · ${activeCard?.frontPayload.word || ''}`" style="width: 540px">
      <div class="capture-form">
        <n-input v-model:value="noteEditForm.contextMeaning" placeholder="核心语境释义" />
        <n-input v-model:value="noteEditForm.polysemyWarning" placeholder="熟词僻义警戒（可选）" />
        <n-input v-model:value="noteEditForm.rootBreakdown" placeholder="词根拆解（可选）" />
        <n-input v-model:value="noteEditForm.memoryHook" placeholder="记忆钩子 / 一句话口诀" />
        <n-input
          v-model:value="noteEditForm.collocationsText"
          type="textarea"
          :autosize="{ minRows: 2, maxRows: 4 }"
          placeholder="高频搭配（多个用逗号或换行分隔）"
        />
      </div>
      <template #footer>
        <div style="display: flex; justify-content: flex-end; gap: 8px">
          <n-button @click="showNoteEditModal = false">取消</n-button>
          <n-button type="primary" :loading="noteEditSaving" @click="submitNoteEdit">保存批注</n-button>
        </div>
      </template>
    </n-modal>

    <!-- 批量 JSON 导入弹窗 -->
    <n-modal v-model:show="showImportModal" preset="card" title="高级批量 JSON 导入词库" style="width: 620px">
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
  height: calc(100vh - 92px);
  min-height: 620px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.vocab-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  flex-shrink: 0;
}

.tb-left,
.tb-right {
  display: flex;
  align-items: center;
  gap: 8px;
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
  gap: 14px;
  font-size: 11px;
  color: var(--text-secondary);
  padding-top: 10px;
  margin-top: auto;
  border-top: 1px dashed var(--border-subtle);
}

.hotkey-legend b {
  color: #5eead4;
}

.vocab-workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 330px;
  gap: 14px;
}

.vocab-main-stage {
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.empty-stage {
  flex: 1;
  width: 100%;
  text-align: center;
  padding: 48px 28px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
}

.flashcard {
  flex: 1;
  min-height: 0;
  width: 100%;
  padding: 26px 32px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  overflow-y: auto;
  background:
    radial-gradient(circle at top left, rgba(45, 212, 191, 0.065), transparent 44%),
    var(--bg-card);
}

.fc-top {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.fc-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.fsrs-dsr-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 11.5px;
  color: var(--text-secondary);
  padding: 6px 10px;
  border-radius: 8px;
  background: rgba(15, 23, 42, 0.55);
  border: 1px solid rgba(148, 163, 184, 0.12);
}

.fsrs-dsr-bar b {
  color: #e2e8f0;
}

.dsr-pill.state {
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 10.5px;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.14);
  border: 1px solid rgba(45, 212, 191, 0.28);
}

.fc-body {
  display: flex;
  flex-direction: column;
  gap: 18px;
  margin: auto 0;
}

.word-hero {
  display: flex;
  align-items: baseline;
  gap: 14px;
}

.word-text {
  font-size: 44px;
  font-weight: 700;
  letter-spacing: 0.4px;
  line-height: 1.1;
}

.phonetic {
  font-size: 16px;
  color: var(--text-secondary);
}

.example-box {
  background: rgba(12, 17, 24, 0.72);
  border-left: 3px solid #2dd4bf;
  padding: 16px 20px;
  border-radius: 10px;
}

.example-en {
  margin: 0 0 8px;
  font-size: 19px;
  line-height: 1.75;
}

.vocab-aside {
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.queue-radar,
.mini-dict {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 14px;
}

.aside-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.aside-title {
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
}

.aside-count {
  font-size: 12px;
  color: #5eead4;
}

.aside-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: var(--text-secondary);
  text-align: center;
  padding: 16px 8px;
}

.qr-list,
.md-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-right: 2px;
}

.qr-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.12);
  background: rgba(15, 23, 42, 0.48);
  color: #cbd5e1;
  text-align: left;
  cursor: pointer;
  transition: all 0.15s ease;
}

.qr-item:hover {
  border-color: rgba(45, 212, 191, 0.4);
}

.qr-item.active {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.12);
  color: #f8fafc;
}

.qr-item.done {
  opacity: 0.45;
}

.qr-idx {
  font-size: 11px;
  color: var(--text-secondary);
  width: 18px;
  flex-shrink: 0;
}

.qr-word {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.qr-meta {
  display: flex;
  align-items: center;
  gap: 5px;
  flex-shrink: 0;
}

.qr-state {
  font-size: 10.5px;
  color: var(--text-secondary);
}

.md-spin {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.md-spin :deep(.n-spin-container),
.md-spin :deep(.n-spin-content) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.md-item {
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid rgba(148, 163, 184, 0.12);
  background: rgba(15, 23, 42, 0.45);
}

.md-row-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.md-word-wrap {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  flex-wrap: wrap;
}

.md-word {
  font-size: 13.5px;
  color: #f8fafc;
}

.md-ph {
  font-size: 11px;
  color: var(--text-secondary);
}

.md-meaning {
  margin-top: 3px;
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.45;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

@media (max-width: 1100px) {
  .vocab-page {
    height: auto;
    min-height: calc(100vh - 92px);
  }

  .vocab-workspace {
    grid-template-columns: 1fr;
  }

  .queue-radar,
  .mini-dict {
    max-height: 300px;
  }
}

.example-cn {
  margin: 0 0 6px;
  font-size: 13px;
  color: #94a3b8;
  line-height: 1.5;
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

.dict-books-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}

.dict-book-card {
  background: rgba(15, 23, 42, 0.65);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 12px 14px;
}

.db-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.db-count {
  font-size: 12px;
  color: #cbd5e1;
}

.db-desc {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.45;
  min-height: 34px;
}

.db-actions {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.dict-search-bar {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 8px;
}

.dict-custom-cta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 8px 10px;
  background: rgba(45, 212, 191, 0.06);
  border: 1px dashed rgba(45, 212, 191, 0.28);
  border-radius: 8px;
  margin-bottom: 12px;
}

.dict-empty {
  text-align: center;
  padding: 36px 16px;
  color: var(--text-secondary);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.dict-result-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.dict-item {
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 10px 12px;
  background: rgba(12, 17, 24, 0.55);
}

.di-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.di-word-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.di-word {
  font-size: 16px;
  color: #f8fafc;
}

.di-phonetic {
  font-size: 12px;
  color: var(--text-secondary);
}

.di-actions {
  display: flex;
  align-items: center;
  gap: 6px;
}

.di-meaning {
  font-size: 13px;
  color: #e2e8f0;
  margin-top: 4px;
}

.di-hook {
  font-size: 12px;
  color: #fde68a;
  margin-top: 4px;
}

.di-example {
  font-size: 12px;
  color: #94a3b8;
  margin-top: 5px;
  line-height: 1.45;
}

.di-ex-cn {
  color: #64748b;
}

.capture-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.cf-row {
  display: flex;
  gap: 8px;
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

.ex-cycle-btn {
  background: transparent;
  border: 1px solid rgba(148, 163, 184, 0.22);
  border-radius: 999px;
  padding: 2px 8px;
  font-size: 11px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.15s ease;
}

.ex-cycle-btn:hover {
  border-color: #2dd4bf;
  color: #5eead4;
}

.di-expand-btn {
  background: transparent;
  border: none;
  padding: 0;
  color: #5eead4;
  font-size: 11.5px;
  cursor: pointer;
}

.forecast-strip {
  margin-bottom: 10px;
  padding: 8px 10px;
  border-radius: 9px;
  background: rgba(10, 15, 25, 0.56);
  border: 1px solid rgba(148, 163, 184, 0.12);
}

.fc-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11px;
  color: #cbd5e1;
  margin-bottom: 6px;
}

.fc-bars {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 5px;
  align-items: end;
}

.fc-col {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
}

.fc-cnt {
  font-size: 9.5px;
  color: var(--text-secondary);
  line-height: 1;
}

.fc-track {
  width: 100%;
  height: 28px;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.fc-bar {
  width: 65%;
  min-height: 3px;
  border-radius: 3px 3px 0 0;
  background: linear-gradient(180deg, #2dd4bf, rgba(45, 212, 191, 0.35));
  transition: height 0.25s ease;
}

.fc-bar.warn {
  background: linear-gradient(180deg, #fbbf24, rgba(245, 158, 11, 0.35));
}

.fc-bar.hot {
  background: linear-gradient(180deg, #fb7185, rgba(244, 63, 94, 0.35));
}

.fc-lbl {
  font-size: 9.5px;
  color: #64748b;
  white-space: nowrap;
}
</style>
