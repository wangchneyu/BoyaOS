<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useMessage } from 'naive-ui'
import { Layers, Sparkles, SplitSquareVertical, Volume2 } from 'lucide-vue-next'
import { api } from '@/api'
import { useAgentStore } from '@/stores/agentStore'
import { useEnglishTimerStore } from '@/stores/englishTimerStore'
import { useHotkeys } from '@/composables/useHotkeys'
import { speakEnglish } from '@/composables/useSpeech'
import type { DueQueueResponse } from '@/types'

const message = useMessage()
const agentStore = useAgentStore()
const englishTimer = useEnglishTimerStore()

const queue = ref<DueQueueResponse | null>(null)
const idx = ref(0)
const layer = ref<number>(0) // 0: 原句, 1: 骨架主干, 2: +逻辑信号, 3: +从句拆解与直译

const card = computed(() => {
  if (!queue.value || idx.value >= queue.value.cards.length) return null
  return queue.value.cards[idx.value]
})

interface Segment {
  text: string
  kind: 'normal' | 'main' | 'logic'
}

const segmentedSentence = computed<Segment[]>(() => {
  const s = card.value?.frontPayload.sentence || ''
  if (!s || layer.value === 0) return [{ text: s, kind: 'normal' }]

  const mainTexts = card.value?.backPayload.mainTexts || []
  const logicSignals = layer.value >= 2 ? card.value?.backPayload.logicSignals || [] : []

  // 基于字符标记数组安全高亮，支持任意子串不出错位
  const marks = new Array<'normal' | 'main' | 'logic'>(s.length).fill('normal')
  for (const mt of mainTexts) {
    if (!mt) continue
    const pos = s.indexOf(mt)
    if (pos >= 0) {
      for (let i = pos; i < pos + mt.length; i++) marks[i] = 'main'
    }
  }
  for (const sig of logicSignals) {
    if (!sig) continue
    let start = 0
    while (true) {
      const pos = s.indexOf(sig, start)
      if (pos < 0) break
      for (let i = pos; i < pos + sig.length; i++) marks[i] = 'logic'
      start = pos + sig.length
    }
  }

  const out: Segment[] = []
  let curKind = marks[0]
  let buf = ''
  for (let i = 0; i < s.length; i++) {
    if (marks[i] !== curKind) {
      out.push({ text: buf, kind: curKind })
      curKind = marks[i]
      buf = s[i]
    } else {
      buf += s[i]
    }
  }
  if (buf) out.push({ text: buf, kind: curKind })
  return out
})

async function loadSentences(extraNew = 0) {
  queue.value = await api.getDueQueue('EN_SENTENCE', false, extraNew)
  idx.value = 0
  layer.value = 0
  syncFocus()
}

function syncFocus() {
  if (!card.value) {
    agentStore.setPageFocus('SENTENCE', null, '长难句队列已清空')
    return
  }
  agentStore.setPageFocus(
    'SENTENCE',
    {
      sentence: card.value.frontPayload.sentence,
      translation: card.value.backPayload.translation
    },
    `长难句：${(card.value.frontPayload.sentence || '').slice(0, 36)}...`
  )
}

async function rate(r: number) {
  if (!card.value) return
  await api.reviewCard(card.value.id, r, false)
  idx.value++
  layer.value = 0
  syncFocus()
  message.success('长难句 FSRS 已记录')
}

useHotkeys((e) => {
  englishTimer.markActivity()
  if (!card.value) return
  if (e.code === 'Space' || e.key === 'ArrowRight') {
    e.preventDefault()
    if (layer.value < 3) layer.value++
  } else if (e.key === 'ArrowLeft' || e.key === 'Backspace') {
    e.preventDefault()
    if (layer.value > 0) layer.value--
  } else if (e.key === '0') {
    layer.value = 0
  } else if (e.key === 'r' || e.key === 'R') {
    speakEnglish(card.value.frontPayload.sentence || '')
  } else if (e.key === 'Enter' && layer.value >= 1) {
    e.preventDefault()
    void rate(3)
  } else if (layer.value >= 1 && (e.key === '1' || e.key === '2' || e.key === '3' || e.key === '4')) {
    void rate(Number(e.key))
  } else if (layer.value === 0 && (e.key === '1' || e.key === '2' || e.key === '3')) {
    layer.value = Number(e.key)
  }
})

onMounted(async () => {
  await Promise.all([loadSentences(), englishTimer.startTracking()])
})

onUnmounted(() => {
  void englishTimer.stopTracking()
})
</script>

<template>
  <div class="sent-page">
    <div class="sent-main">
      <div v-if="!card" class="boya-card empty-box">
        <SplitSquareVertical :size="38" color="#2dd4bf" />
        <h3>今日长难句剥洋葱训练已完成！</h3>
        <p>想加练真题难句时，可直接加练新句，或在右侧召唤 BoyaAgent 贴入句子一键生成剥洋葱卡片入库。</p>
        <div style="display: flex; gap: 10px; justify-content: center; flex-wrap: wrap">
          <n-button v-if="queue && queue.newTotal > 0" type="primary" @click="loadSentences(3)">
            加练 +3 句新长难句
          </n-button>
          <n-button secondary @click="loadSentences(0)">刷新队列</n-button>
        </div>
      </div>

      <div v-else class="boya-card peeler-card">
        <div class="peeler-head">
          <div style="display: flex; gap: 8px; align-items: center; flex-wrap: wrap">
            <span class="boya-mono en-timer-pill" :class="{ active: englishTimer.isActive }">
              <i class="en-dot" />
              今日英语专注 {{ englishTimer.formattedTime }}
            </span>
            <n-tag size="small" type="info" :bordered="false">{{ card.frontPayload.source || '英一长难句' }}</n-tag>
            <span class="boya-mono" style="font-size: 12px; color: var(--text-secondary)">
              {{ idx + 1 }} / {{ queue?.cards.length }}
            </span>
            <n-button circle size="tiny" quaternary @click="speakEnglish(card.frontPayload.sentence || '')" title="R 朗读全句">
              <template #icon><Volume2 :size="15" /></template>
            </n-button>
          </div>
          <n-button
            size="small"
            secondary
            type="primary"
            @click="agentStore.openWithFocus('SENTENCE', { sentence: card.frontPayload.sentence, clauses: card.backPayload.clauses }, '追问当前长难句结构')"
          >
            <template #icon><Sparkles :size="14" /></template>
            语法追问
          </n-button>
        </div>

        <div class="peeler-focus">
          <div class="sentence-stage" :class="{ dimmed: layer >= 1 }">
            <span
              v-for="(seg, i) in segmentedSentence"
              :key="i"
              :class="[`seg-${seg.kind}`]"
            >{{ seg.text }}</span>
          </div>

          <!-- 3 层剥洋葱开关 -->
          <div class="layer-bar">
            <n-button-group size="small">
              <n-button :type="layer === 0 ? 'primary' : 'default'" @click="layer = 0">0 原句盲看</n-button>
              <n-button :type="layer === 1 ? 'primary' : 'default'" @click="layer = 1">
                <template #icon><Layers :size="13" /></template>
                1 剥离主干骨架
              </n-button>
              <n-button :type="layer === 2 ? 'primary' : 'default'" @click="layer = 2">2 标出逻辑信号</n-button>
              <n-button :type="layer === 3 ? 'primary' : 'default'" @click="layer = 3">3 从句树 + 直译</n-button>
            </n-button-group>
          </div>

          <div v-if="layer >= 3" class="breakdown-box">
            <div class="clause-list">
              <div v-for="(cl, ci) in card.backPayload.clauses" :key="ci" class="clause-item">
                <n-tag size="tiny" type="success">{{ cl.type }}</n-tag>
                <code class="clause-txt">{{ cl.text }}</code>
                <span class="clause-role">→ {{ cl.role }}</span>
              </div>
            </div>
            <div class="translation-box">
              <b>精准直译：</b>{{ card.backPayload.translation }}
            </div>
          </div>

          <div v-if="layer >= 1" class="rate-row">
            <span style="font-size: 12px; color: var(--text-secondary)">按掌握度排期：</span>
            <n-button size="small" type="error" secondary @click="rate(1)">1 重来 ({{ card.intervalPreviews[1] }})</n-button>
            <n-button size="small" type="warning" secondary @click="rate(2)">2 困难 ({{ card.intervalPreviews[2] }})</n-button>
            <n-button size="small" type="primary" @click="rate(3)">3 顺利拆出 ({{ card.intervalPreviews[3] }})</n-button>
            <n-button size="small" type="success" secondary @click="rate(4)">4 秒懂 ({{ card.intervalPreviews[4] }})</n-button>
          </div>
        </div>

        <div class="hotkey-legend boya-mono">
          <span><b>Space / →</b> 剥下一层</span>
          <span><b>←</b> 回退</span>
          <span><b>0</b> 原句</span>
          <span><b>R</b> 朗读全句</span>
          <span><b>1-4</b> 排期</span>
          <span><b>Enter</b> 顺利拆出</span>
        </div>
      </div>
    </div>

    <!-- 右侧长难句队列与 3 步法工作台 -->
    <aside class="sent-aside">
      <div class="boya-card sent-queue-card">
        <div class="sa-head">
          <span class="sa-title">今日难句队列</span>
          <div style="display: flex; align-items: center; gap: 6px">
            <n-button v-if="queue && queue.newTotal > 0" size="tiny" quaternary type="primary" @click="loadSentences(3)">
              +3 新句
            </n-button>
            <span class="boya-mono sa-count">
              {{ card ? idx + 1 : queue?.cards.length || 0 }} / {{ queue?.cards.length || 0 }}
            </span>
          </div>
        </div>

        <div v-if="!queue?.cards.length" class="sa-empty">今日长难句已全部攻克</div>
        <div v-else class="sq-list">
          <button
            v-for="(item, i) in queue.cards"
            :key="item.id"
            type="button"
            class="sq-item"
            :class="{ active: i === idx && !!card, done: i < idx || !card }"
            @click="idx = i; layer = 0; syncFocus()"
          >
            <div class="sq-top">
              <span class="boya-mono sq-idx">#{{ i + 1 }}</span>
              <n-tag size="tiny" type="info" :bordered="false">{{ item.frontPayload.source || '英一真题' }}</n-tag>
              <span class="boya-mono sq-status">
                {{ i < idx || !card ? '已过' : i === idx ? '当前' : '待拆' }}
              </span>
            </div>
            <div class="sq-snippet">{{ item.frontPayload.sentence }}</div>
          </button>
        </div>
      </div>

      <div class="boya-card peeler-guide-card">
        <div class="sa-head" style="margin-bottom: 10px">
          <span class="sa-title">英一长难句 3 步剥洋葱法</span>
          <Layers :size="15" color="#2dd4bf" />
        </div>
        <div class="pg-steps">
          <div class="pg-step">
            <span class="boya-mono pg-num">01</span>
            <div>
              <b>剥离主干骨架</b>
              <p>先剔除介词短语、插入语和从句，锁定唯一主谓宾（<span style="color:#5eead4">青色高亮</span>）。</p>
            </div>
          </div>
          <div class="pg-step">
            <span class="boya-mono pg-num amber">02</span>
            <div>
              <b>抓准逻辑信号</b>
              <p>标出转折 / 因果 / 让步 / 否定连接词（<span style="color:#fbbf24">琥珀色</span>），预判作者态度。</p>
            </div>
          </div>
          <div class="pg-step">
            <span class="boya-mono pg-num">03</span>
            <div>
              <b>从句树与顺译</b>
              <p>展开修饰成分关系树并核对精准直译，防止长定语倒装误读。</p>
            </div>
          </div>
        </div>
        <n-button
          block
          size="small"
          secondary
          type="primary"
          style="margin-top: 12px"
          @click="agentStore.openWithFocus('SENTENCE', { sentence: card?.frontPayload?.sentence, action: 'ADD_SENTENCE' }, '贴入英一真题难句并拆解入库')"
        >
          <template #icon><Sparkles :size="13" /></template>
          召唤 BoyaAgent 贴入新难句
        </n-button>
      </div>
    </aside>
  </div>
</template>

<style scoped>
.sent-page {
  height: calc(100vh - 92px);
  min-height: 600px;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 14px;
}

.sent-main {
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.empty-box {
  flex: 1;
  width: 100%;
  text-align: center;
  padding: 46px 28px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
}

.peeler-card {
  flex: 1;
  min-height: 0;
  width: 100%;
  padding: 26px 32px;
  display: flex;
  flex-direction: column;
  gap: 18px;
  overflow-y: auto;
  background:
    radial-gradient(circle at top left, rgba(56, 189, 248, 0.065), transparent 44%),
    var(--bg-card);
}

.peeler-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.peeler-focus {
  display: flex;
  flex-direction: column;
  gap: 18px;
  margin: auto 0;
}

.sentence-stage {
  font-size: 23px;
  line-height: 1.85;
  padding: 22px 26px;
  border-radius: 12px;
  background: rgba(12, 17, 24, 0.72);
  border: 1px solid var(--border-subtle);
}

.sentence-stage.dimmed .seg-normal {
  color: #64748b;
  transition: color 0.2s ease;
}

.seg-main {
  color: #5eead4;
  font-weight: 700;
  background: rgba(45, 212, 191, 0.12);
  padding: 2px 4px;
  border-radius: 4px;
}

.seg-logic {
  color: #fbbf24;
  font-weight: 700;
  background: rgba(245, 158, 11, 0.16);
  padding: 2px 5px;
  border-radius: 4px;
}

.breakdown-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
  border-top: 1px solid var(--border-subtle);
  padding-top: 14px;
}

.clause-item {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  background: rgba(12, 17, 24, 0.5);
  margin-bottom: 6px;
}

.clause-txt {
  color: #e2e8f0;
  font-size: 13px;
}

.clause-role {
  font-size: 12px;
  color: var(--text-secondary);
}

.translation-box {
  padding: 12px 14px;
  border-radius: 8px;
  background: rgba(45, 212, 191, 0.08);
  font-size: 14.5px;
  line-height: 1.7;
}

.rate-row {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}

.en-timer-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  padding: 2px 9px;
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

.sent-aside {
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sent-queue-card {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 14px;
}

.peeler-guide-card {
  flex-shrink: 0;
  padding: 15px;
}

.sa-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.sa-title {
  font-size: 13px;
  font-weight: 600;
  color: #e2e8f0;
}

.sa-count {
  font-size: 12px;
  color: #5eead4;
}

.sa-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  color: var(--text-secondary);
  padding: 20px 8px;
}

.sq-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 10px;
  padding-right: 2px;
}

.sq-item {
  width: 100%;
  padding: 9px 10px;
  border-radius: 9px;
  border: 1px solid rgba(148, 163, 184, 0.12);
  background: rgba(15, 23, 42, 0.48);
  color: #cbd5e1;
  text-align: left;
  cursor: pointer;
  transition: all 0.15s ease;
}

.sq-item:hover {
  border-color: rgba(45, 212, 191, 0.4);
}

.sq-item.active {
  border-color: #2dd4bf;
  background: rgba(45, 212, 191, 0.11);
  color: #f8fafc;
}

.sq-item.done {
  opacity: 0.48;
}

.sq-top {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 5px;
}

.sq-idx {
  font-size: 11px;
  color: var(--text-secondary);
}

.sq-status {
  margin-left: auto;
  font-size: 10.5px;
  color: var(--text-secondary);
}

.sq-snippet {
  font-size: 12px;
  line-height: 1.45;
  color: #94a3b8;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.pg-steps {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.pg-step {
  display: flex;
  align-items: flex-start;
  gap: 9px;
  font-size: 12px;
  line-height: 1.45;
  color: #94a3b8;
}

.pg-step b {
  display: block;
  color: #e2e8f0;
  margin-bottom: 2px;
}

.pg-step p {
  margin: 0;
}

.pg-num {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 700;
  color: #5eead4;
  background: rgba(45, 212, 191, 0.12);
  border: 1px solid rgba(45, 212, 191, 0.28);
}

.pg-num.amber {
  color: #fbbf24;
  background: rgba(245, 158, 11, 0.12);
  border-color: rgba(245, 158, 11, 0.28);
}

@media (max-width: 1080px) {
  .sent-page {
    height: auto;
    min-height: calc(100vh - 92px);
    grid-template-columns: 1fr;
  }

  .sent-queue-card {
    max-height: 280px;
  }
}
</style>
