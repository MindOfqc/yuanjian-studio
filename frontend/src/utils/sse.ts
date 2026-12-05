/**
 * SSE
 */

export interface SSEMessage {
  type: string
  content?: string
  titleOptions?: Array<{ mainTitle: string; subTitle: string }>
  outline?: Array<{ section: number; title: string; points: string[] }>
  imageRequirements?: unknown[]
  image?: Record<string, unknown>
  images?: API.ImageItem[]
  bodyImages?: number | string
  coverImages?: number | string
  fullContent?: string
  message?: string
  [key: string]: unknown
}

export interface SSEOptions {
  onMessage: (message: SSEMessage) => void
  onOpen?: () => void
  onError?: (error: Event) => void
  onComplete?: () => void
  onRecovered?: () => void
  onReplayUnavailable?: () => void
}

/** A reconnecting SSE connection. Calling close also cancels pending retries. */
export interface SSEConnection {
  close: () => void
}

export const connectSSE = (taskId: string, options: SSEOptions): SSEConnection => {
  const { onMessage, onOpen, onError, onComplete, onRecovered, onReplayUnavailable } = options
  let source: EventSource | null = null
  let retryTimer: ReturnType<typeof setTimeout> | undefined
  let closed = false
  let opened = false
  let hasReportedError = false
  let lastEventId = ''

  const close = () => {
    closed = true
    if (retryTimer !== undefined) clearTimeout(retryTimer)
    source?.close()
    source = null
  }

  const open = () => {
    if (closed) return
    const query = lastEventId ? `?lastEventId=${encodeURIComponent(lastEventId)}` : ''
    const current = new EventSource(`/api/article/progress/${encodeURIComponent(taskId)}${query}`)
    source = current

    current.onopen = () => {
      if (closed || source !== current) return
      hasReportedError = false
    }

    current.onmessage = (event) => {
      if (closed || source !== current) return
      let msg: SSEMessage
      try {
        msg = JSON.parse(event.data) as SSEMessage
      } catch (error) {
        console.error('SSE 消息解析失败:', error)
        return
      }
      if (msg.type === 'SSE_READY') {
        if (event.lastEventId) lastEventId = event.lastEventId
        if (!opened) {
          opened = true
          onOpen?.()
        }
        return
      }
      if (msg.type === 'SSE_RESET') {
        onReplayUnavailable?.()
        return
      }
      if (msg.type === 'SSE_REPLAY_DONE') {
        onRecovered?.()
        return
      }
      onMessage(msg)
      if (event.lastEventId) lastEventId = event.lastEventId
      if (msg.type === 'ALL_COMPLETE' || msg.type === 'ERROR') {
        close()
        onComplete?.()
      }
    }

    current.onerror = (error) => {
      if (closed || source !== current) return
      current.close()
      source = null
      if (!hasReportedError) {
        hasReportedError = true
        onError?.(error)
      }
      if (!closed) retryTimer = setTimeout(open, 3000)
    }
  }

  open()
  return { close }
}

export const closeSSE = (connection: SSEConnection | null) => {
  connection?.close()
}
