import { ref } from 'vue'

export type AmbientKind = 'OFF' | 'RAIN' | 'BROWN'

/**
 * 纯 Web Audio API 合成的柔和环境白噪音（零外部音频文件依赖）。
 */
export function useAmbientSound() {
  const kind = ref<AmbientKind>('OFF')
  let ctx: AudioContext | null = null
  let source: AudioBufferSourceNode | null = null
  let gainNode: GainNode | null = null

  function stop() {
    try {
      source?.stop()
      source?.disconnect()
      gainNode?.disconnect()
      if (ctx && ctx.state !== 'closed') {
        void ctx.close()
      }
    } catch {
      // ignore
    }
    source = null
    gainNode = null
    ctx = null
    kind.value = 'OFF'
  }

  function start(next: AmbientKind) {
    stop()
    if (next === 'OFF') return
    try {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext
      if (!AudioCtx) return
      ctx = new AudioCtx()
      const bufferSize = ctx.sampleRate * 4
      const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate)
      const data = buffer.getChannelData(0)

      if (next === 'BROWN') {
        let lastOut = 0
        for (let i = 0; i < bufferSize; i++) {
          const white = Math.random() * 2 - 1
          data[i] = (lastOut + 0.02 * white) / 1.02
          lastOut = data[i]
          data[i] *= 2.4
        }
      } else {
        // 柔和细雨粉红噪声近似
        let b0 = 0, b1 = 0, b2 = 0
        for (let i = 0; i < bufferSize; i++) {
          const white = Math.random() * 2 - 1
          b0 = 0.997 * b0 + white * 0.029
          b1 = 0.985 * b1 + white * 0.032
          b2 = 0.950 * b2 + white * 0.048
          data[i] = (b0 + b1 + b2 + white * 0.06) * 0.45
        }
      }

      source = ctx.createBufferSource()
      source.buffer = buffer
      source.loop = true

      const filter = ctx.createBiquadFilter()
      filter.type = 'lowpass'
      filter.frequency.value = next === 'BROWN' ? 420 : 1200

      gainNode = ctx.createGain()
      gainNode.gain.setValueAtTime(0.001, ctx.currentTime)
      gainNode.gain.exponentialRampToValueAtTime(0.06, ctx.currentTime + 0.8)

      source.connect(filter)
      filter.connect(gainNode)
      gainNode.connect(ctx.destination)
      source.start()
      kind.value = next
    } catch {
      stop()
    }
  }

  return { kind, start, stop }
}
