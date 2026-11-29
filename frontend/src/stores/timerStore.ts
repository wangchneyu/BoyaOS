import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { api } from '@/api'
import type { FocusSessionLog, SubjectType } from '@/types'

const STORAGE_KEY = 'boyaos_active_timer_v1'

interface SavedTimerState {
  sessionId: number | null
  mode: 'FOCUS' | 'REST'
  subject: SubjectType
  durationMinutes: number
  breakMinutes: number
  startedAtMs: number
  lastSessionIdForRest: number | null
  intention?: string
}

export const useTimerStore = defineStore('timer', () => {
  const mode = ref<'IDLE' | 'FOCUS' | 'REST'>('IDLE')
  const zenActive = ref(false)
  const intention = ref('')
  const sessionId = ref<number | null>(null)
  const subject = ref<SubjectType>('MATH')
  const durationMinutes = ref(75)
  const breakMinutes = ref(15)
  const startedAtMs = ref<number>(0)
  const nowMs = ref<number>(Date.now())
  const pendingQualitySession = ref<FocusSessionLog | null>(null)
  const zombieSessions = ref<FocusSessionLog[]>([])
  const lastSessionIdForRest = ref<number | null>(null)

  let tickHandle: number | null = null

  function ensureTick() {
    if (tickHandle !== null) return
    tickHandle = window.setInterval(() => {
      nowMs.value = Date.now()
    }, 500)
  }

  function stopTick() {
    if (tickHandle !== null) {
      clearInterval(tickHandle)
      tickHandle = null
    }
  }

  const targetSeconds = computed(() =>
    mode.value === 'REST' ? breakMinutes.value * 60 : durationMinutes.value * 60
  )

  const elapsedSeconds = computed(() => {
    if (mode.value === 'IDLE' || !startedAtMs.value) return 0
    return Math.max(0, Math.floor((nowMs.value - startedAtMs.value) / 1000))
  })

  const remainingSeconds = computed(() => Math.max(0, targetSeconds.value - elapsedSeconds.value))
  const isFinished = computed(() => mode.value !== 'IDLE' && remainingSeconds.value === 0)
  const progressPercent = computed(() => {
    if (targetSeconds.value === 0) return 0
    return Math.min(100, Math.round((elapsedSeconds.value / targetSeconds.value) * 100))
  })

  function persist() {
    if (mode.value === 'IDLE') {
      localStorage.removeItem(STORAGE_KEY)
      return
    }
    const payload: SavedTimerState = {
      sessionId: sessionId.value,
      mode: mode.value,
      subject: subject.value,
      durationMinutes: durationMinutes.value,
      breakMinutes: breakMinutes.value,
      startedAtMs: startedAtMs.value,
      lastSessionIdForRest: lastSessionIdForRest.value,
      intention: intention.value
    }
    localStorage.setItem(STORAGE_KEY, JSON.stringify(payload))
  }

  async function initFromStorageAndServer() {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (raw) {
      try {
        const parsed = JSON.parse(raw) as SavedTimerState
        mode.value = parsed.mode
        sessionId.value = parsed.sessionId
        subject.value = parsed.subject
        durationMinutes.value = parsed.durationMinutes
        breakMinutes.value = parsed.breakMinutes
        startedAtMs.value = parsed.startedAtMs
        lastSessionIdForRest.value = parsed.lastSessionIdForRest
        intention.value = parsed.intention || ''
        zenActive.value = true
        nowMs.value = Date.now()
        ensureTick()
      } catch {
        localStorage.removeItem(STORAGE_KEY)
      }
    }
    const running = await api.listRunningFocus()
    zombieSessions.value = running.filter((r) => r.id !== sessionId.value)
  }

  async function startFocus(subj: SubjectType, focusMin: number, breakMin: number, goalText = '') {
    const created = await api.startFocus(subj, focusMin)
    sessionId.value = created.id
    subject.value = subj
    durationMinutes.value = focusMin
    breakMinutes.value = breakMin
    intention.value = goalText.trim()
    startedAtMs.value = new Date(created.startedAt).getTime()
    mode.value = 'FOCUS'
    zenActive.value = true
    nowMs.value = Date.now()
    ensureTick()
    persist()
  }

  function openQualitySettlement() {
    if (!sessionId.value) return
    pendingQualitySession.value = {
      id: sessionId.value,
      studyDate: '',
      phaseCode: '',
      subject: subject.value,
      durationMinutes: Math.max(1, Math.round(elapsedSeconds.value / 60)),
      restCompleted: false,
      isBackfill: false,
      status: 'RUNNING',
      startedAt: new Date(startedAtMs.value).toISOString()
    }
  }

  async function settleQuality(qualityMode: 'DEEP_OUTPUT' | 'PASSIVE_WATCH', enterRest: boolean) {
    if (!pendingQualitySession.value) return
    const id = pendingQualitySession.value.id
    const mins = Math.max(1, Math.min(240, pendingQualitySession.value.durationMinutes || durationMinutes.value))
    await api.completeFocus(id, qualityMode, false, mins)
    pendingQualitySession.value = null

    if (enterRest) {
      lastSessionIdForRest.value = id
      sessionId.value = null
      mode.value = 'REST'
      startedAtMs.value = Date.now()
      nowMs.value = Date.now()
      ensureTick()
      persist()
    } else {
      resetToIdle()
    }
  }

  async function finishRest() {
    // 专注块完成休息标记已在完成时可选；若由休息自然结束，也允许更新或直接重置
    resetToIdle()
  }

  async function abandonCurrent() {
    if (sessionId.value) {
      await api.abandonFocus(sessionId.value)
    }
    resetToIdle()
  }

  function resetToIdle() {
    mode.value = 'IDLE'
    zenActive.value = false
    intention.value = ''
    sessionId.value = null
    startedAtMs.value = 0
    lastSessionIdForRest.value = null
    stopTick()
    persist()
  }

  return {
    mode,
    zenActive,
    intention,
    sessionId,
    subject,
    durationMinutes,
    breakMinutes,
    elapsedSeconds,
    remainingSeconds,
    isFinished,
    progressPercent,
    pendingQualitySession,
    zombieSessions,
    initFromStorageAndServer,
    startFocus,
    openQualitySettlement,
    settleQuality,
    finishRest,
    abandonCurrent,
    resetToIdle
  }
})
