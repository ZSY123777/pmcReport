import { bootstrapPvaAuth } from './bootstrapAuth'

export async function mountPvaApp(app, selector = '#app') {
  await bootstrapPvaAuth()
  app.mount(selector)
}
