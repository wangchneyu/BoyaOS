export type HeatmapTheme = 'JADE' | 'AMBER' | 'GREEN'
export type SubjectType = 'MATH' | 'CS408' | 'ENGLISH' | 'POLITICS' | 'PREHEAT'
export type QualityMode = 'DEEP_OUTPUT' | 'PASSIVE_WATCH'

export interface AppSetting {
  id: number
  targetSchool: string
  examDate: string
  bufferMode: boolean
  dailyNewLimit: number
  bufferReviewCap: number
  heatmapTheme: HeatmapTheme
  llmBaseUrl: string
  llmModel: string
  llmProxyHost: string
  llmProxyPort: number
  cityName?: string
  cityLat?: number
  cityLon?: number
  shareJournalMoodWithAgent?: boolean
  updatedAt?: string
}

export interface ScheduleSlot {
  slot: string
  timeRange: string
  subject: string
  title: string
  abMode?: boolean
  politicsFrom?: string
}

export interface ChecklistTemplateItem {
  key: string
  label: string
  done?: boolean
}

export interface StudyPhaseConfig {
  id: number
  phaseCode: string
  phaseName: string
  sortOrder: number
  startDate: string
  endDate: string
  targetRetention: number
  focusMinutes: number
  breakMinutes: number
  description: string
  scheduleTemplate: ScheduleSlot[]
  enabledModules: string[]
  defaultChecklist: ChecklistTemplateItem[]
  isManualActive: boolean
}

export interface CurrentPhaseView {
  activePhase: StudyPhaseConfig
  mode: 'AUTO' | 'MANUAL'
  studyDate: string
  examDate: string
  countdownDays: number
  settings: AppSetting
}

export interface FocusSessionLog {
  id: number
  studyDate: string
  phaseCode: string
  subject: SubjectType
  durationMinutes: number
  qualityMode?: QualityMode
  restCompleted: boolean
  isBackfill: boolean
  status: 'RUNNING' | 'COMPLETED' | 'ABANDONED'
  startedAt: string
  completedAt?: string
}

export interface HeatmapDayCell {
  date: string
  level: number
  deepBlocks: number
  passiveBlocks: number
  totalMinutes: number
  subjectCounts: Record<string, number>
  fsrsReviewed: number
  recallRate: number
  englishStudySeconds: number
  brainDumpDone: boolean
  hasJournal: boolean
  energyScore?: number | null
  journalExcerpt: string
}

export interface HeatmapResponse {
  subjectFilter: string
  from: string
  to: string
  today: string
  activeDays: number
  totalDeepBlocks: number
  totalPassiveBlocks: number
  phases: StudyPhaseConfig[]
  days: HeatmapDayCell[]
}

export interface DailyHabitLog {
  id: number
  studyDate: string
  phaseCode: string
  checklistJson: ChecklistTemplateItem[]
  neuralReplayCount: number
  englishStudySeconds: number
  brainDumpDone: boolean
}

export interface StudySnapshot {
  deepBlocks: number
  passiveBlocks: number
  totalMinutes: number
  subjects: Record<string, number>
  fsrsReviewed: number
  recallRate: number
  neuralReplays: number
  englishStudyMinutes?: number
  brainDumpDone: boolean
  heatmapLevel: number
}

export interface DailyJournal {
  id: number
  entryDate: string
  title: string
  content: string
  moodScore?: number | null
  energyScore?: number | null
  studySnapshot: StudySnapshot
  dietPayload: Record<string, unknown>
  updatedAt: string
}

export interface JournalView {
  date: string
  entry: DailyJournal | null
  liveSnapshot: StudySnapshot
}

export interface JournalCalendarItem {
  date: string
  title: string
  moodScore?: number | null
  energyScore?: number | null
  hasContent: boolean
  excerpt: string
}

export interface RootFamily {
  id: number
  rootText: string
  coreMeaning: string
  logicNote: string
}

export interface VocabExample {
  en: string
  highlight: string
  source: string
}

export interface ClauseItem {
  type: string
  text: string
  role: string
}

export interface FsrsCardView {
  id: number
  domain: 'EN_VOCAB' | 'EN_SENTENCE' | 'CS408_CONCEPT'
  subjectTag: string
  rootFamilyId: number | null
  rootFamily: RootFamily | null
  priority: number
  suspended: boolean
  frontPayload: {
    word?: string
    phonetic?: string
    examples?: VocabExample[]
    sentence?: string
    source?: string
  }
  backPayload: {
    contextMeaning?: string
    polysemyWarning?: string
    rootBreakdown?: string
    memoryHook?: string
    collocations?: string[]
    mainTexts?: string[]
    logicSignals?: string[]
    clauses?: ClauseItem[]
    translation?: string
  }
  difficulty: number
  stability: number
  reps: number
  lapses: number
  state: 'NEW' | 'LEARNING' | 'REVIEW' | 'RELEARNING'
  dueAt: string
  intervalPreviews: Record<number, string>
}

export interface DueQueueResponse {
  domain: string
  bufferMode: boolean
  targetRetention: number
  dueTotal: number
  newTotal: number
  reviewedToday: number
  cards: FsrsCardView[]
}

export interface RootFamilySummary {
  root: RootFamily
  words: {
    cardId: number
    word: string
    contextMeaning: string
    state: string
    suspended: boolean
  }[]
}

export interface WeeklyInsights {
  from: string
  to: string
  deepBlocks: number
  passiveBlocks: number
  totalFsrsReviews: number
  weeklyRecallRate: number
  subjectMinutes: Record<string, number>
  dailyTrend: {
    date: string
    deepBlocks: number
    fsrsReviewed: number
    recallRate: number
    moodScore?: number | null
    energyScore?: number | null
  }[]
}

export interface AgentSession {
  id: number
  title: string
  contextDomain: string
  createdAt: string
  updatedAt: string
}

export interface AgentMessage {
  id: number
  sessionId: number
  role: 'user' | 'assistant'
  content: string
  actionPayload?: {
    kind: 'VOCAB' | 'SENTENCE'
    items: Record<string, unknown>[]
  } | null
  createdAt: string
}

export interface StudyContextSnapshot {
  targetSchool: string
  activePhaseCode: string
  activePhaseName: string
  phaseMode: string
  examDate: string
  examCountdownDays: number
  bufferMode: boolean
  weeklyBalance: {
    deepBlocks: number
    passiveBlocks: number
    weeklyRecallRate: number
    subjectMinutes: Record<string, number>
    avgEnergyScore?: number | null
  }
  vocabDueCount: number
  sentenceDueCount: number
  stubbornVocab: {
    cardId: number
    word: string
    contextMeaning: string
    lapses: number
  }[]
  knowledgeGraphContext: {
    completedNodes: string[]
    learningNodes: string[]
    notStartedNodes: string[]
    crossLinksForCurrentLearning: string[]
  }
  wellnessContext?: {
    avgSleepHours?: number | null
    avgSleepScore?: number | null
    huaweiImportedDays: number
    carbCrashDays: number
    lateCaffeineDays: number
    insights: string[]
    weather?: WeatherBrief | null
  }
  personalMemories?: string[]
  agentPolicy: {
    mode: string
    neverRefuseOutOfStage: boolean
    instruction: string
  }
}

export type MasteryStatus = 'NOT_STARTED' | 'LEARNING' | 'COMPLETED'
export type Cs408Subject = 'DS' | 'CO' | 'OS' | 'CN'

export interface KnowledgeNode {
  id: number
  subject: Cs408Subject
  nodeCode: string
  title: string
  masteryStatus: MasteryStatus
  summaryTags: string[]
  posX: number
  posY: number
  updatedAt?: string
}

export interface KnowledgeEdge {
  id: number
  sourceNodeId: number
  targetNodeId: number
  relationType: 'PREREQUISITE' | 'SHARED_MECHANISM' | 'ANALOGY' | 'EXTENDS'
  description: string
}

export interface GraphView {
  nodes: KnowledgeNode[]
  edges: KnowledgeEdge[]
  stats: Record<string, { total: number; completed: number; learning: number; notStarted: number }>
}

export interface WellnessPayload {
  sleep?: {
    source?: 'MANUAL_QUICK' | 'HUAWEI_IMPORT'
    durationHours?: number | null
    sleepScore?: number | null
    nap?: 'NONE' | 'SHORT_20' | 'LONG_40'
    bedtime?: string
    wakeTime?: string
    deepMinutes?: number
    lightMinutes?: number
    remMinutes?: number
    awakeMinutes?: number
    restingHr?: number
  }
  diet?: {
    breakfast?: 'ATE' | 'SKIPPED'
    lunch?: 'BALANCED' | 'HIGH_CARB' | 'LIGHT'
    dinner?: 'NORMAL' | 'HEAVY_LATE'
    caffeine?: 'NONE' | 'BEFORE_14' | 'AFTER_14'
    hydrated?: boolean
    veggiesFruit?: boolean
    walked?: boolean
  }
}

export interface WeeklyWellnessView {
  from: string
  to: string
  avgSleepHours?: number | null
  avgSleepScore?: number | null
  huaweiImportedDays: number
  carbCrashDays: number
  lateCaffeineDays: number
  insights: string[]
  days: {
    date: string
    sleepHours?: number | null
    sleepScore?: number | null
    deepMinutes?: number | null
    sleepSource: string
    lunch: string
    caffeine: string
    deepBlocks: number
    recallRate: number
  }[]
}

export interface HuaweiImportResult {
  importedDays: number
  dates: string[]
  message: string
}

export interface AgentMemory {
  id: number
  category: 'STUDY' | 'SLEEP' | 'DIET' | 'CLOTHING' | 'HABIT' | 'MOOD'
  content: string
  pinned: boolean
  updatedAt?: string
}

export interface WeatherBrief {
  city: string
  online: boolean
  currentTemp?: number | null
  tempMin?: number | null
  tempMax?: number | null
  rainProb: number
  condition: string
  clothingTip: string
}

export interface CompanionBriefing {
  phaseName: string
  countdownDays: number
  weather: WeatherBrief
  avgSleepHours?: number | null
  avgSleepScore?: number | null
  suggestBufferMode: boolean
  lines: string[]
}
