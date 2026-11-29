import { onMounted, onUnmounted } from 'vue'

export function isTypingInInput(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false
  const tag = target.tagName.toLowerCase()
  return tag === 'input' || tag === 'textarea' || tag === 'select' || target.isContentEditable
}

export function useHotkeys(handler: (e: KeyboardEvent) => void) {
  const onKeyDown = (e: KeyboardEvent) => {
    if (isTypingInInput(e.target) && !e.altKey && !e.ctrlKey && !e.metaKey) {
      return
    }
    handler(e)
  }

  onMounted(() => window.addEventListener('keydown', onKeyDown))
  onUnmounted(() => window.removeEventListener('keydown', onKeyDown))
}
