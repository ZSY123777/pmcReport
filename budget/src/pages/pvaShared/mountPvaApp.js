import { bootstrapPvaAuth } from './bootstrapAuth'
import './pvaDocumentMode.css'

/** @typedef {'scroll' | 'lock'} PvaDocumentMode */

const DOC_CLASS = {
  scroll: 'pva-doc-scroll',
  lock: 'pva-doc-lock'
}

/** @param {PvaDocumentMode} mode */
export function applyPvaDocumentMode(mode = 'scroll') {
  const root = document.documentElement
  root.classList.remove(DOC_CLASS.scroll, DOC_CLASS.lock)
  root.classList.add(mode === 'lock' ? DOC_CLASS.lock : DOC_CLASS.scroll)
}

/**
 * @param {import('vue').App} app
 * @param {string} [selector]
 * @param {{ documentMode?: PvaDocumentMode }} [options]
 */
export async function mountPvaApp(app, selector = '#app', options = {}) {
  applyPvaDocumentMode(options.documentMode ?? 'scroll')
  await bootstrapPvaAuth()
  app.mount(selector)
}
