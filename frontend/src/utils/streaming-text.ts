/** SSE content events are deltas, including repeated or prefix-matching fragments. */
export const appendStreamingText = (current: string, chunk: unknown): string => {
  return typeof chunk === 'string' ? current + chunk : current
}
