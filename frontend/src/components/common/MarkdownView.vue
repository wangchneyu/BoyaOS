<script setup lang="ts">
import { computed } from 'vue'
import { marked } from 'marked'
import katex from 'katex'
import DOMPurify from 'dompurify'
import 'katex/dist/katex.min.css'

const props = withDefaults(
  defineProps<{
    content: string
    emptyText?: string
  }>(),
  {
    emptyText: '暂无内容'
  }
)

marked.setOptions({
  gfm: true,
  breaks: true
})

const renderedHtml = computed(() => {
  const raw = (props.content || '').trim()
  if (!raw) return ''

  // 1. 保护代码块与行内代码，避免其中的 $ 符号被当成公式
  const codePlaceholders: string[] = []
  let text = raw.replace(/```[\s\S]*?```|`[^`\n]+`/g, (match) => {
    const token = `@@BOYA_CODE_${codePlaceholders.length}@@`
    codePlaceholders.push(match)
    return token
  })

  // 2. 提取 $$...$$ 块级公式和 $...$ 行内公式并用 KaTeX 渲染
  const mathHtmlList: string[] = []
  text = text.replace(/\$\$([\s\S]+?)\$\$/g, (_, expr: string) => {
    const html = katex.renderToString(expr.trim(), { displayMode: true, throwOnError: false })
    const token = `@@BOYA_MATH_${mathHtmlList.length}@@`
    mathHtmlList.push(`<div class="boya-math-block">${html}</div>`)
    return token
  })

  text = text.replace(/(?<!\\)\$([^$\n]+?)\$/g, (_, expr: string) => {
    const html = katex.renderToString(expr.trim(), { displayMode: false, throwOnError: false })
    const token = `@@BOYA_MATH_${mathHtmlList.length}@@`
    mathHtmlList.push(html)
    return token
  })

  // 3. 还原代码块并交给 marked 解析，再经 DOMPurify 清洗
  text = text.replace(/@@BOYA_CODE_(\d+)@@/g, (_, idx) => codePlaceholders[Number(idx)] ?? '')
  const parsed = marked.parse(text, { async: false }) as string
  const sanitized = DOMPurify.sanitize(parsed)

  // 4. 还原安全由 KaTeX 产生的公式 HTML
  return sanitized.replace(/@@BOYA_MATH_(\d+)@@/g, (_, idx) => mathHtmlList[Number(idx)] ?? '')
})
</script>

<template>
  <div v-if="renderedHtml" class="boya-md" v-html="renderedHtml" />
  <div v-else class="boya-md-empty">{{ emptyText }}</div>
</template>

<style scoped>
.boya-md-empty {
  font-size: 12px;
  color: var(--text-secondary);
}

.boya-md {
  font-size: 13px;
  line-height: 1.65;
  color: #e2e8f0;
  word-break: break-word;
}

.boya-md :deep(h1),
.boya-md :deep(h2),
.boya-md :deep(h3),
.boya-md :deep(h4) {
  color: #f8fafc;
  font-weight: 600;
  margin: 12px 0 6px;
  line-height: 1.35;
}

.boya-md :deep(h1) {
  font-size: 17px;
  border-bottom: 1px solid var(--border-subtle);
  padding-bottom: 4px;
}

.boya-md :deep(h2) {
  font-size: 15px;
  color: #5eead4;
}

.boya-md :deep(h3) {
  font-size: 13.5px;
  color: #93c5fd;
}

.boya-md :deep(p) {
  margin: 0 0 8px;
}

.boya-md :deep(p:last-child) {
  margin-bottom: 0;
}

.boya-md :deep(ul),
.boya-md :deep(ol) {
  margin: 4px 0 8px;
  padding-left: 18px;
}

.boya-md :deep(li) {
  margin: 2px 0;
}

.boya-md :deep(blockquote) {
  margin: 6px 0 8px;
  padding: 6px 10px;
  border-left: 3px solid #2dd4bf;
  background: rgba(45, 212, 191, 0.08);
  border-radius: 0 6px 6px 0;
  color: #cbd5e1;
}

.boya-md :deep(code) {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  padding: 1px 5px;
  border-radius: 4px;
  background: rgba(148, 163, 184, 0.16);
  color: #fde68a;
}

.boya-md :deep(pre) {
  margin: 8px 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: rgba(8, 13, 20, 0.9);
  border: 1px solid var(--border-subtle);
  overflow-x: auto;
}

.boya-md :deep(pre code) {
  padding: 0;
  background: transparent;
  color: #e2e8f0;
  font-size: 12px;
  line-height: 1.5;
}

.boya-md :deep(table) {
  width: 100%;
  border-collapse: collapse;
  margin: 8px 0;
  font-size: 12px;
}

.boya-md :deep(th),
.boya-md :deep(td) {
  border: 1px solid var(--border-subtle);
  padding: 5px 8px;
  text-align: left;
}

.boya-md :deep(th) {
  background: rgba(30, 41, 59, 0.65);
  color: #5eead4;
}

.boya-md :deep(strong) {
  color: #f8fafc;
}

.boya-md :deep(.boya-math-block) {
  overflow-x: auto;
  padding: 4px 0;
}
</style>
