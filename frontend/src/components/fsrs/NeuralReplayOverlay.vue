<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { playGentleChime } from '@/composables/useChime'

const props = defineProps<{ visible: boolean }>()
const emit = defineEmits<{ (e: 'done'): void }>()

const secondsLeft = ref(15)
let timer: number | null = null

watch(
  () => props.visible,
  (v) => {
    if (v) {
      secondsLeft.value = 15
      timer = window.setInterval(() => {
        secondsLeft.value--
        if (secondsLeft.value <= 0) {
          stopTimer()
          playGentleChime()
          emit('done')
        }
      }, 1000)
    } else {
      stopTimer()
    }
  }
)

function stopTimer() {
  if (timer !== null) {
    clearInterval(timer)
    timer = null
  }
}

onUnmounted(stopTimer)
</script>

<template>
  <div v-if="visible" class="replay-overlay">
    <div class="replay-box">
      <div class="replay-badge">清醒期神经重放 · Neural Replay</div>
      <div class="replay-num boya-mono">{{ secondsLeft }}s</div>
      <p class="replay-tip">
        请闭眼静默 15 秒，在脑中快速回放刚才刷过的词根与语境。<br />
        <strong>严禁看手机信息流</strong>——大脑此刻正在以约 20 倍速巩固刚才的神经通路。
      </p>
      <n-button size="small" quaternary @click="emit('done')">提前结束</n-button>
    </div>
  </div>
</template>

<style scoped>
.replay-overlay {
  position: fixed;
  inset: 0;
  z-index: 2000;
  background: rgba(8, 12, 18, 0.94);
  backdrop-filter: blur(8px);
  display: flex;
  align-items: center;
  justify-content: center;
}

.replay-box {
  max-width: 460px;
  text-align: center;
  padding: 36px 28px;
  border-radius: 16px;
  border: 1px solid rgba(45, 212, 191, 0.3);
  background: #111822;
}

.replay-badge {
  font-size: 12px;
  color: #5eead4;
  letter-spacing: 1px;
  margin-bottom: 12px;
}

.replay-num {
  font-size: 56px;
  font-weight: 700;
  color: #f8fafc;
  margin-bottom: 14px;
}

.replay-tip {
  font-size: 14px;
  line-height: 1.8;
  color: var(--text-secondary);
  margin-bottom: 20px;
}
</style>
