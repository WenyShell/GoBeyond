import MarkdownIt from 'markdown-it'

const markdown = new MarkdownIt({ html: false, breaks: true })
const validateLink = markdown.validateLink

// Keep markdown-it's escaping and URL checks. Only allow web URLs, mail and relative links.
markdown.validateLink = (url) => {
  const normalized = url.replace(/%(?:[01][a-f0-9]|20|7f)/gi, '').replace(/[\u0000-\u0020\u007f-\u009f]/g, '').replace(/\\/g, '/')
  const scheme = /^[a-z][a-z0-9+.-]*:/i.exec(normalized)?.[0]
  return validateLink(url) && (!scheme || /^(https?|mailto):$/i.test(scheme))
}

markdown.renderer.rules.link_open = (tokens, index, options, env, renderer) => {
  const token = tokens[index]
  const href = token.attrGet('href')
  if (/^(?:https?:|mailto:|[\\/]{2})/i.test(href)) {
    token.attrSet('target', '_blank')
    token.attrSet('rel', 'noopener noreferrer')
  }
  return renderer.renderToken(tokens, index, options)
}

// Show image descriptions without requesting arbitrary remote resources.
markdown.renderer.rules.image = (tokens, index) => markdown.utils.escapeHtml(tokens[index].content)

markdown.renderer.rules.table_open = () => '<div class="ai-table-scroll" tabindex="0" role="region" aria-label="回复表格"><table>\n'
markdown.renderer.rules.table_close = () => '</table></div>\n'

export function renderAssistantMarkdown(text) {
  return typeof text === 'string' ? markdown.render(text) : ''
}
