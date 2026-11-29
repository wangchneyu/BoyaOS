import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { api } from '@/api'

/**
 * 主动防挂机英语学习计时器：
 * 仅当停留在英语页面、标签页可见且最近 60 秒内有键盘/鼠标交互时才累加秒数，
 * 每 15 秒及页面离开时同步写入 PostgreSQL。
 */
export const useEnglishTimerStore = defineStore('englishTimer', () => {
  const totalSecondsToday = ref(0)
  const unsyncedSeconds = ref(0)
  const tracking = ref(false)
  const lastActivityMs = ref(Date.now())
  const isVisible = ref(true)

  let tickTimer: number | null = null
  let listenersAttached = false

  const isActive = computed(() => {
    if (!tracking.value || !isVisible.value) return false
    return Date.now() - lastActivityMs.value <= 60_000
  })

  const formattedTime = computed(() => {
    const mins = Math.floor(totalSecondsToday.value / 60)
    const secs = totalSecondsToday.value % 60
    return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`
  })

  function markActivity() {
    lastActivityMs.value = Date.now()
  }

  function handleVisibility() {
    isVisible.value = document.visibilityState === 'visible'
    if (isVisible.value) {
      markActivity()
    } else {
      void flush()
    }
  }

  function attachListeners() {
    if (listenersAttached) return
    listenersAttached = true
    window.addEventListener('keydown', markActivity, { passive: true })
    window.addEventListener('pointerdown', markActivity, { passive: true })
    document.addEventListener('visibilitychange', handleVisibility)
  }

  function detachListeners() {
    if (!listenersAttached) return
    listenersAttached = false
    window.removeEventListener('keydown', markActivity)
    window.removeEventListener('pointerdown', markActivity)
    document.removeEventListener('visibilitychange', handleVisibility)
  }

  async function flush() {
    const delta = unsyncedSeconds.value
    if (delta <= 0) return
    unsyncedSeconds.value = 0
    try {
      const updated = await api.addEnglishStudySeconds(delta)
      totalSecondsToday.value = Math.max(totalSecondsToday.value, updated.englishStudySeconds || 0)
    } catch {
      unsyncedSeconds.value += delta
    }
  }

  async function startTracking() {
    tracking.value = true
    isVisible.value = document.visibilityState === 'visible'
    markActivity()
    attachListeners()
    try {
      const habit = await api.getTodayHabits()
      totalSecondsToday.value = Math.max(totalSecondsToday.value, habit.englishStudySeconds || 0)
    } catch {
      // ignore initial hydration glitch
    }
    if (tickTimer === null) {
      tickTimer = window.setInterval(() => {
        if (isActive.value) {
          totalSecondsToday.value += 1
          unsyncedSeconds.value += 1
          if (unsyncedSeconds.value >= 15) {
            void flush()
          }
        }
      }, 1000)
    }
  }

  async function stopTracking() {
    tracking.value = false
    if (tickTimer !== null) {
      clearInterval(tickTimer)
      tickTimer = null
    }
    detachListeners()
    await flush()
  }

  return {
    totalSecondsToday,
    isActive,
    formattedTime,
    markActivity,
    startTracking,
    stopTracking,
    flush
  }
})
