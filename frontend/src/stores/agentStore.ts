import { defineStore } from 'pinia'
import { ref } from 'vue'
import { api } from '@/api'
import type { AgentMessage, AgentSession, StudyContextSnapshot } from '@/types'

const LLM_KEY_STORAGE = 'boyaos_local_llm_key'

export const useAgentStore = defineStore('agent', () => {
  const open = ref(false)
  const fullscreen = ref(false)
  const contextDomain = ref<string>('GENERAL')
  const focusContext = ref<Record<string, unknown> | null>(null)
  const focusSummaryText = ref('')
  const studyContext = ref<StudyContextSnapshot | null>(null)
  const sessions = ref<AgentSession[]>([])
  const activeSessionId = ref<number | null>(null)
  const messages = ref<AgentMessage[]>([])
  const streaming = ref(false)
  const activeToolHint = ref('')
  const localApiKey = ref<string>(localStorage.getItem(LLM_KEY_STORAGE) || '')

  function setLocalApiKey(key: string) {
    localApiKey.value = key.trim()
    if (localApiKey.value) {
      localStorage.setItem(LLM_KEY_STORAGE, localApiKey.value)
    } else {
      localStorage.removeItem(LLM_KEY_STORAGE)
    }
  }

  function setPageFocus(domain: string, focus: Record<string, unknown> | null, summary: string) {
    contextDomain.value = domain
    focusContext.value = focus
    focusSummaryText.value = summary
  }

  async function openWithFocus(domain?: string, focus?: Record<string, unknown> | null, summary?: string) {
    if (domain) contextDomain.value = domain
    if (focus !== undefined) focusContext.value = focus
    if (summary !== undefined) focusSummaryText.value = summary
    open.value = true
    await refreshContextAndSessions()
  }

  async function refreshContextAndSessions() {
    const [ctx, list] = await Promise.all([api.getStudyContext(), api.listAgentSessions()])
    studyContext.value = ctx
    sessions.value = list
  }

  async function loadSession(sessionId: number) {
    activeSessionId.value = sessionId
    messages.value = await api.listAgentMessages(sessionId)
  }

  function startNewSession() {
    activeSessionId.value = null
    messages.value = []
  }

  async function removeSession(sessionId: number) {
    await api.deleteAgentSession(sessionId)
    if (activeSessionId.value === sessionId) startNewSession()
    sessions.value = await api.listAgentSessions()
  }

  async function sendMessage(text: string) {
    const trimmed = text.trim()
    if (!trimmed || streaming.value) return
    streaming.value = true
    activeToolHint.value = ''

    const tempUserId = Date.now()
    const tempAiId = Date.now() + 1
    messages.value.push({
      id: tempUserId,
      sessionId: activeSessionId.value || 0,
      role: 'user',
      content: trimmed,
      createdAt: new Date().toISOString()
    })
    messages.value.push({
      id: tempAiId,
      sessionId: activeSessionId.value || 0,
      role: 'assistant',
      content: '',
      actionPayload: null,
      createdAt: new Date().toISOString()
    })

    const aiMsg = messages.value[messages.value.length - 1]

    try {
      const headers: Record<string, string> = { 'Content-Type': 'application/json' }
      if (localApiKey.value) {
        headers['X-LLM-Key'] = localApiKey.value
      }
      const res = await fetch('/api/agent/chat/stream', {
        method: 'POST',
        headers,
        body: JSON.stringify({
          sessionId: activeSessionId.value,
          contextDomain: contextDomain.value,
          message: trimmed,
          focusContext: focusContext.value
        })
      })
      if (!res.ok || !res.body) {
        throw new Error(`流式连接失败 (${res.status})`)
      }

      const reader = res.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''

      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        const events = buffer.split('\n\n')
        buffer = events.pop() || ''
        for (const evt of events) {
          const lines = evt.split('\n')
          let eventName = 'message'
          let dataStr = ''
          for (const l of lines) {
            if (l.startsWith('event:')) eventName = l.slice(6).trim()
            else if (l.startsWith('data:')) dataStr += l.slice(5).trim()
          }
          if (!dataStr) continue
          const data = JSON.parse(dataStr)
          if (eventName === 'session') {
            activeSessionId.value = data.sessionId
          } else if (eventName === 'tool') {
            activeToolHint.value = `正在读取 ${data.name}...`
          } else if (eventName === 'delta') {
            activeToolHint.value = ''
            aiMsg.content += data.text || ''
          } else if (eventName === 'action') {
            aiMsg.actionPayload = data
          } else if (eventName === 'error') {
            aiMsg.content = `⚠️ ${data.message || '调用出错'}`
          }
        }
      }
      sessions.value = await api.listAgentSessions()
    } catch (e) {
      aiMsg.content = `⚠️ ${(e as Error).message}`
    } finally {
      streaming.value = false
      activeToolHint.value = ''
    }
  }

  return {
    open,
    fullscreen,
    contextDomain,
    focusContext,
    focusSummaryText,
    studyContext,
    sessions,
    activeSessionId,
    messages,
    streaming,
    activeToolHint,
    localApiKey,
    setLocalApiKey,
    setPageFocus,
    openWithFocus,
    refreshContextAndSessions,
    loadSession,
    startNewSession,
    removeSession,
    sendMessage
  }
})
