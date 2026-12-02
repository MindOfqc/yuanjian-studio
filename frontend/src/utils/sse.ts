/**
 * SSE
 */

export interface SSEMessage {
  type: string
  data?: any
  [key: string]: any
}

export interface SSEOptions {
  onMessage: (message: SSEMessage) => void
  onOpen?: () => void
  onError?: (error: Event) => void
  onComplete?: () => void
}

/** A reconnecting SSE connection. Calling close also cancels pending retries. */
export interface SSEConnection {
  close: () => void
}

export const connectSSE = (taskId: string, options: SSEOptions): SSEConnection => {
  const { onMessage, onOpen, onError, onComplete } = options
  let source: EventSource | null = null
  let retryTimer: ReturnType<typeof setTimeout> | undefined
  let closed = false
  let opened = false
  let hasReportedError = false

  const close = () => {
    closed = true
    if (retryTimer !== undefined) clearTimeout(retryTimer)
    source?.close()
    source = null
  }

  const open = () => {
    if (closed) return
    const current = new EventSource(`/api/article/progress/${encodeURIComponent(taskId)}`)
    source = current

    current.onopen = () => {
      if (closed || source !== current) return
      hasReportedError = false
      // Starting the task is a one-time action, not a reconnect callback.
      if (!opened) {
        opened = true
        onOpen?.()
      }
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
      onMessage(msg)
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
