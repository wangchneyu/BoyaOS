import { del, get, post, put, request } from './client'
import type {
  AddDictWordReq,
  AgentMemory,
  AgentMessage,
  AgentSession,
  AiDraftCard,
  AppSetting,
  BookImportResult,
  CardSnapshot,
  CompanionBriefing,
  CreateConceptCardReq,
  CurrentPhaseView,
  DailyHabitLog,
  DictSearchResult,
  DictStats,
  DueQueueResponse,
  FocusSessionLog,
  FsrsCardView,
  FsrsForecastDay,
  GraphView,
  HeatmapResponse,
  HuaweiImportResult,
  JournalCalendarItem,
  JournalView,
  KnowledgeEdge,
  KnowledgeNode,
  MistakeReason,
  MistakeRecordView,
  MistakeStats,
  MistakeSubject,
  RecommendedNode,
  ReviewCardResponse,
  RootFamilySummary,
  StudyContextSnapshot,
  StudyPhaseConfig,
  UpdateCardNoteReq,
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
  getDueQueue: (
    domain: 'EN_VOCAB' | 'EN_SENTENCE' | 'CS408_CONCEPT',
    interleaved = true,
    extraNew = 0,
    stubbornOnly = false
  ) =>
    get<DueQueueResponse>(
      `/api/cards/due?domain=${domain}&interleaved=${interleaved}&extraNew=${extraNew}&stubbornOnly=${stubbornOnly}`
    ),
  listCardsByTag: (domain: 'CS408_CONCEPT' | 'EN_VOCAB' | 'EN_SENTENCE', tag: string) =>
    get<FsrsCardView[]>(`/api/cards/by-tag?domain=${domain}&tag=${encodeURIComponent(tag)}`),
  createConceptCard: (body: CreateConceptCardReq) =>
    post<FsrsCardView>('/api/cards/concept', body),
  getFsrsForecast: (domain: 'EN_VOCAB' | 'EN_SENTENCE' | 'CS408_CONCEPT' = 'EN_VOCAB', days = 7) =>
    get<FsrsForecastDay[]>(`/api/cards/forecast?domain=${domain}&days=${days}`),
  searchCards: (domain = '', q = '', suspendedOnly = false, stubbornOnly = false) =>
    get<FsrsCardView[]>(
      `/api/cards/search?domain=${domain}&q=${encodeURIComponent(q)}&suspendedOnly=${suspendedOnly}&stubbornOnly=${stubbornOnly}`
    ),
  reviewCard: (id: number, rating: number, interleaved = true) =>
    post<ReviewCardResponse>(`/api/cards/${id}/review`, { rating, interleaved }),
  undoReviewCard: (reviewLogId: number | null | undefined, snapshot: CardSnapshot) =>
    post<FsrsCardView>('/api/cards/review-undo', { reviewLogId, snapshot }),
  updateCardNote: (id: number, body: UpdateCardNoteReq) =>
    put<FsrsCardView>(`/api/cards/${id}/note`, body),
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
  getGraphRecommendations: (limit = 3) => get<RecommendedNode[]>(`/api/graph/recommend?limit=${limit}`),
  updateGraphNode: (
    id: number,
    body: Partial<{ masteryStatus: string; title: string; summaryTags: string[]; posX: number; posY: number; noteMd: string }>
  ) => put<KnowledgeNode>(`/api/graph/nodes/${id}`, body),
  createGraphNode: (body: { subject: string; title: string; summaryTags?: string[]; posX?: number; posY?: number }) =>
    post<KnowledgeNode>('/api/graph/nodes', body),
  deleteGraphNode: (id: number) => del<void>(`/api/graph/nodes/${id}`),
  createGraphEdge: (body: { sourceNodeId: number; targetNodeId: number; relationType: string; description?: string }) =>
    post<KnowledgeEdge>('/api/graph/edges', body),
  deleteGraphEdge: (id: number) => del<void>(`/api/graph/edges/${id}`),

  // V2.5: Full-Subject Mistakes & Spaced Re-Practice
  listMistakes: (params?: {
    subject?: string
    nodeId?: number
    reason?: string
    dueOnly?: boolean
    masteryLevel?: number
    q?: string
  }) => {
    const sp = new URLSearchParams()
    if (params?.subject && params.subject !== 'ALL') sp.set('subject', params.subject)
    if (params?.nodeId) sp.set('nodeId', String(params.nodeId))
    if (params?.reason && params.reason !== 'ALL') sp.set('reason', params.reason)
    if (params?.dueOnly) sp.set('dueOnly', 'true')
    if (params?.masteryLevel !== undefined) sp.set('masteryLevel', String(params.masteryLevel))
    if (params?.q) sp.set('q', params.q)
    const qs = sp.toString()
    return get<MistakeRecordView[]>(`/api/mistakes${qs ? '?' + qs : ''}`)
  },
  getMistakeStats: () => get<MistakeStats>('/api/mistakes/stats'),
  createMistake: (body: {
    subject: MistakeSubject
    knowledgeNodeId?: number | null
    title: string
    questionText?: string
    mistakeReason: MistakeReason
    solutionNote?: string
    sourceBook?: string
    dueImmediately?: boolean
  }) => post<MistakeRecordView>('/api/mistakes', body),
  updateMistake: (
    id: number,
    body: Partial<{
      subject: MistakeSubject
      knowledgeNodeId: number | null
      title: string
      questionText: string
      mistakeReason: MistakeReason
      solutionNote: string
      sourceBook: string
    }>
  ) => put<MistakeRecordView>(`/api/mistakes/${id}`, body),
  reviewMistake: (id: number, passed: boolean) =>
    post<MistakeRecordView>(`/api/mistakes/${id}/review`, { passed }),
  deleteMistake: (id: number) => del<void>(`/api/mistakes/${id}`),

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
  getBriefing: () => get<CompanionBriefing>('/api/companion/briefing'),

  // V2.5: Built-in KaoYan Dictionary & Fast Word Capture
  getDictStats: () => get<DictStats>('/api/dict/stats'),
  lookupDict: (q = '', scope = 'ALL', limit = 24) =>
    get<DictSearchResult[]>(`/api/dict/lookup?q=${encodeURIComponent(q)}&scope=${scope}&limit=${limit}`),
  importDictBook: (book: 'CORE' | 'FULL', limit = 200, mergeExisting = true) =>
    post<BookImportResult>('/api/dict/import-book', { book, limit, mergeExisting }),
  addDictWord: (body: AddDictWordReq) =>
    post<{ action: string; cardId: number; word: string }>('/api/dict/add-word', body),
  draftUnknownWord: (word: string, sentence = '', apiKey = '') =>
    request<AiDraftCard>('/api/dict/ai-draft', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(apiKey ? { 'X-LLM-Api-Key': apiKey } : {})
      },
      body: JSON.stringify({ word, sentence })
    })
}
