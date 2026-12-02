import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'
import ts from 'typescript'

const source = await readFile(new URL('../src/utils/streaming-text.ts', import.meta.url), 'utf8')
const js = ts.transpile(source, { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 })
const { appendStreamingText } = await import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`)

test('preserves repeated and prefix-matching fragments during streaming or replay', () => {
  const chunks = ['a', 'a', 'ab', 'a', 'null', '\n']
  assert.equal(chunks.reduce(appendStreamingText, ''), 'aaabanull\n')
})

test('ignores missing content without altering existing output', () => {
  assert.equal(appendStreamingText('已有正文', undefined), '已有正文')
  assert.equal(appendStreamingText('已有正文', null), '已有正文')
})
