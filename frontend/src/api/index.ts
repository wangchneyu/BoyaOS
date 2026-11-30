import { del, get, post, put } from './client'
import type {
  AgentMemory,
  AgentMessage,
  AgentSession,
  AppSetting,
  CompanionBriefing,
  CurrentPhaseView,
  DailyHabitLog,
  DueQueueResponse,
  FocusSessionLog,
  FsrsCardView,
  GraphView,
  HeatmapResponse,
  HuaweiImportResult,
  JournalCalendarItem,
  JournalView,
  KnowledgeEdge,
  KnowledgeNode,
  RootFamilySummary,
  StudyContextSnapshot,
  StudyPhaseConfig,
  WeatherBrief,
  WeeklyInsights,
  WeeklyWellnessView,
  WellnessPayload
} from '@/types'

export const api = {
  // Phase & Settings
  getSettings: () => get<AppSetting>('/api/settings'),
  updateSettings: (body: Partial<AppSetting>) => put<AppSetting>('/api/settings', body),
  listPhases: () => get<StudyPhaseConfig[]>('/api/phases'),
  getCurrentPhase: () => get<CurrentPhaseView>('/api/phases/current'),
  updatePhase: (code: string, body: Partial<StudyPhaseConfig>) =>
    put<StudyPhaseConfig>(`/api/phases/${code}`, body),
  overridePhase: (code: string) => post<CurrentPhaseView>(`/api/phases/override/${code}`),
  resetAutoPhase: () => post<CurrentPhaseView>('/api/phases/auto'),

  // Focus & Heatmap & Insights
  listRunningFocus: () => get<FocusSessionLog[]>('/api/focus/running'),
  listTodayFocus: () => get<FocusSessionLog[]>('/api/focus/today'),
  startFocus: (subject: string, durationMinutes?: number) =>
    post<FocusSessionLog>('/api/focus/start', { subject, durationMinutes }),
  completeFocus: (id: number, qualityMode: string, restCompleted: boolean, actualMinutes?: number) =>
    post<FocusSessionLog>(`/api/focus/${id}/complete`, { qualityMode, restCompleted, actualMinutes }),
  abandonFocus: (id: number) => post<FocusSessionLog>(`/api/focus/${id}/abandon`),
  backfillFocus: (body: { subject: string; durationMinutes: number; qualityMode: string; restCompleted: boolean }) =>
    post<FocusSessionLog>('/api/focus/backfill', body),
  getHeatmap: (subject = 'ALL') => get<HeatmapResponse>(`/api/heatmap?subject=${encodeURIComponent(subject)}`),
  getWeeklyInsights: () => get<WeeklyInsights>('/api/insights/weekly'),

  // Habits & Journal
  getTodayHabits: () => get<DailyHabitLog>('/api/habits/today'),
  toggleHabit: (key: string, done?: boolean, brainDumpDone?: boolean) =>
    post<DailyHabitLog>('/api/habits/today/toggle', { key, done, brainDumpDone }),
  incrementNeuralReplay: () => post<DailyHabitLog>('/api/habits/today/neural-replay'),
  addEnglishStudySeconds: (deltaSeconds: number) =>
    post<DailyHabitLog>('/api/habits/today/english-time', { deltaSeconds }),
  getJournal: (date: string) => get<JournalView>(`/api/journal/${date}`),
  saveJournal: (date: string, body: { title?: string; content?: string; moodScore?: number | null; energyScore?: number | null }) =>
    put<JournalView>(`/api/journal/${date}`, body),
  syncJournalSnapshot: (date: string) => post<JournalView>(`/api/journal/${date}/sync-snapshot`),
  getJournalCalendar: (month: string) => get<JournalCalendarItem[]>(`/api/journal/calendar?month=${month}`),

  // FSRS & Import
  getDueQueue: (domain: 'EN_VOCAB' | 'EN_SENTENCE', interleaved = true) =>
    get<DueQueueResponse>(`/api/cards/due?domain=${domain}&interleaved=${interleaved}`),
  searchCards: (domain = '', q = '', suspendedOnly = false) =>
    get<FsrsCardView[]>(`/api/cards/search?domain=${domain}&q=${encodeURIComponent(q)}&suspendedOnly=${suspendedOnly}`),
  reviewCard: (id: number, rating: number, interleaved = true) =>
    post<{ card: FsrsCardView; scheduledDays: number }>(`/api/cards/${id}/review`, { rating, interleaved }),
  toggleSuspend: (id: number, suspended?: boolean) =>
    post<FsrsCardView>(`/api/cards/${id}/suspend${suspended !== undefined ? `?suspended=${suspended}` : ''}`),
  listRoots: () => get<RootFamilySummary[]>('/api/roots'),
  importVocabPack: (items: unknown[]) => post<{ created: number; merged: number }>('/api/import/vocab-pack', { items }),
  importSentences: (items: unknown[]) => post<{ created: number; merged: number }>('/api/import/sentences', { items }),

  // BoyaAgent & Export
  getStudyContext: () => get<StudyContextSnapshot>('/api/agent/study-context'),
  getPromptPreview: (focusContextText: string, question: string) =>
    post<{ prompt: string }>('/api/agent/prompt-preview', { focusContextText, question }),
  listAgentSessions: () => get<AgentSession[]>('/api/agent/sessions'),
  listAgentMessages: (sessionId: number) => get<AgentMessage[]>(`/api/agent/sessions/${sessionId}/messages`),
  deleteAgentSession: (sessionId: number) => del<void>(`/api/agent/sessions/${sessionId}`),
  exportSnapshot: () => get<Record<string, unknown>>('/api/export/snapshot'),

  // V2: 408 Knowledge Graph
  getGraph: () => get<GraphView>('/api/graph'),
  updateGraphNode: (id: number, body: Partial<{ masteryStatus: string; title: string; summaryTags: string[]; posX: number; posY: number }>) =>
    put<KnowledgeNode>(`/api/graph/nodes/${id}`, body),
  createGraphNode: (body: { subject: string; title: string; summaryTags?: string[]; posX?: number; posY?: number }) =>
    post<KnowledgeNode>('/api/graph/nodes', body),
  deleteGraphNode: (id: number) => del<void>(`/api/graph/nodes/${id}`),
  createGraphEdge: (body: { sourceNodeId: number; targetNodeId: number; relationType: string; description?: string }) =>
    post<KnowledgeEdge>('/api/graph/edges', body),
  deleteGraphEdge: (id: number) => del<void>(`/api/graph/edges/${id}`),

  // V2: Wellness (Sleep + Diet + Huawei Watch Import)
  saveDailyWellness: (date: string, payload: WellnessPayload) =>
    put<WellnessPayload>(`/api/wellness/${date}`, payload),
  importHuaweiSleep: async (file: File): Promise<HuaweiImportResult> => {
    const formData = new FormData()
    formData.append('file', file)
    const resp = await fetch('/api/wellness/import/huawei', { method: 'POST', body: formData })
    const json = await resp.json()
    if (!resp.ok || json.code !== 0) {
      throw new Error(json.message || `HTTP ${resp.status}`)
    }
    return json.data as HuaweiImportResult
  },
  getWeeklyWellness: () => get<WeeklyWellnessView>('/api/wellness/weekly'),

  // V2: Companion (Personal Memories + Weather + Briefing)
  listMemories: () => get<AgentMemory[]>('/api/companion/memories'),
  createMemory: (body: { category: string; content: string; pinned?: boolean }) =>
    post<AgentMemory>('/api/companion/memories', body),
  updateMemory: (id: number, body: Partial<{ category: string; content: string; pinned: boolean }>) =>
    put<AgentMemory>(`/api/companion/memories/${id}`, body),
  deleteMemory: (id: number) => del<void>(`/api/companion/memories/${id}`),
  getWeather: () => get<WeatherBrief>('/api/companion/weather'),
  getBriefing: () => get<CompanionBriefing>('/api/companion/briefing')
}
