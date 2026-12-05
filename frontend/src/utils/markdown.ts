/**
 * Markdown 工具函数
 */
import DOMPurify from 'dompurify'
import { marked } from 'marked'

/**
 * 将 Markdown 转换为 HTML
 * @param markdown Markdown 内容
 */
export const markdownToHtml = (markdown: string): string => {
  const html = marked.parse(markdown) as string
  return DOMPurify.sanitize(html)
}
