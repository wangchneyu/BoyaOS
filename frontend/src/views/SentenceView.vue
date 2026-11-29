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

async function loadSentences() {
  queue.value = await api.getDueQueue('EN_SENTENCE', false)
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
    <div v-if="!card" class="boya-card empty-box">
      <SplitSquareVertical :size="34" color="#2dd4bf" />
      <h3>今日长难句剥洋葱训练已完成！</h3>
      <p>想加练真题难句时，直接在右侧 BoyaAgent 抽屉贴入句子即可一键生成剥洋葱卡片入库。</p>
      <n-button type="primary" secondary @click="loadSentences">刷新队列</n-button>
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
            <template #icon><Volume2 :size="14" /></template>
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
</template>

<style scoped>
.sent-page {
  display: flex;
  justify-content: center;
  padding-top: 10px;
}

.empty-box {
  max-width: 520px;
  width: 100%;
  text-align: center;
  padding: 46px 24px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.peeler-card {
  max-width: 860px;
  width: 100%;
  padding: 26px 30px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.peeler-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.sentence-stage {
  font-size: 22px;
  line-height: 1.75;
  padding: 20px;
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
  font-size: 14px;
  line-height: 1.65;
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
  gap: 12px;
  font-size: 11px;
  color: var(--text-secondary);
  padding-top: 8px;
  border-top: 1px dashed var(--border-subtle);
}

.hotkey-legend b {
  color: #5eead4;
}
</style>
