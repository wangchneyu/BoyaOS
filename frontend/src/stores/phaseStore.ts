import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { api } from '@/api'
import type { AppSetting, CurrentPhaseView, StudyPhaseConfig } from '@/types'

export const usePhaseStore = defineStore('phase', () => {
  const current = ref<CurrentPhaseView | null>(null)
  const phases = ref<StudyPhaseConfig[]>([])
  const previewPhaseCode = ref<string | null>(null)
  const loading = ref(false)

  const displayPhase = computed<StudyPhaseConfig | null>(() => {
    if (previewPhaseCode.value) {
      return phases.value.find((p) => p.phaseCode === previewPhaseCode.value) || current.value?.activePhase || null
    }
    return current.value?.activePhase || null
  })

  const isPreviewing = computed(() => Boolean(previewPhaseCode.value && previewPhaseCode.value !== current.value?.activePhase.phaseCode))

  async function refresh() {
    loading.value = true
    try {
      const [cur, all] = await Promise.all([api.getCurrentPhase(), api.listPhases()])
      current.value = cur
      phases.value = all
    } finally {
      loading.value = false
    }
  }

  async function overridePhase(code: string) {
    previewPhaseCode.value = null
    current.value = await api.overridePhase(code)
    phases.value = await api.listPhases()
  }

  async function resetAuto() {
    previewPhaseCode.value = null
    current.value = await api.resetAutoPhase()
    phases.value = await api.listPhases()
  }

  async function updateSettings(patch: Partial<AppSetting>) {
    await api.updateSettings(patch)
    await refresh()
  }

  async function updatePhaseConfig(code: string, patch: Partial<StudyPhaseConfig>) {
    await api.updatePhase(code, patch)
    await refresh()
  }

  function setPreview(code: string | null) {
    previewPhaseCode.value = code
  }

  return {
    current,
    phases,
    previewPhaseCode,
    displayPhase,
    isPreviewing,
    loading,
    refresh,
    overridePhase,
    resetAuto,
    updateSettings,
    updatePhaseConfig,
    setPreview
  }
})
