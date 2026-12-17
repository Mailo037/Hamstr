import { desktop, findMedia, playlist, webLink } from './download.js'
import { youtubeId } from './youtube.js'

const text = key => chrome.i18n.getMessage(key)
const get = id => document.getElementById(id)
document.documentElement.lang = chrome.i18n.getUILanguage()
for (const el of document.querySelectorAll('[data-text]')) el.textContent = text(el.dataset.text)

function connection(online) {
  get('status').classList.toggle('online', online)
  get('status').textContent = text(online ? 'connected' : 'standalone')
}
desktop('ping').then(() => connection(true), () => connection(false))

function bind(button, target, link) {
  button.onclick = async () => {
    button.disabled = true
    let result
    try {
      result = await chrome.runtime.sendMessage({ target, url: link() })
    } catch { result = 'failed' }
    button.disabled = false
    if (result === 'offline' || result === 'queued') connection(result === 'queued')
    get('feedback').className = ['started', 'queued', 'opened'].includes(result) ? 'success' : 'error'
    get('feedback').textContent = text(result)
  }
}
for (const target of ['app', 'chrome']) bind(get(target), target, () => get('link').value)

function addMedia(url) {
  const row = document.createElement('div')
  row.className = 'item'
  const name = document.createElement('span')
  const parsed = new URL(url)
  name.textContent = parsed.pathname.split('/').pop() || parsed.hostname
  try { name.textContent = decodeURIComponent(name.textContent) } catch {}
  name.title = url
  row.append(name)
  for (const target of playlist(url) ? ['app'] : ['app', 'chrome']) {
    const button = document.createElement('button')
    button.textContent = target === 'app' ? 'Hamstr' : '↓ Chrome'
    button.title = text(target)
    if (target === 'chrome') button.className = 'direct'
    bind(button, target, () => url)
    row.append(button)
  }
  get('list').append(row)
}

const [tab] = await chrome.tabs.query({ active: true, currentWindow: true })
const page = webLink(tab?.url)
if (page && !get('link').value) get('link').value = page
function updateHint() {
  const url = webLink(get('link').value)
  const video = url && youtubeId(url)
  document.querySelector('section').hidden = !!video
  get('feedback').className = ''
  get('feedback').textContent = text(video ? 'youtubeHint' : 'hint')
  get('chrome').textContent = text(video ? 'saveMp4' : 'chrome')
}
get('link').addEventListener('input', updateHint)
updateHint()
if (tab?.id != null) {
  chrome.action.setBadgeText({ tabId: tab.id, text: '' })
  chrome.action.setTitle({ tabId: tab.id, title: 'Hamstr' })
}
if (page) {
  try {
    const [{ result }] = await chrome.scripting.executeScript({ target: { tabId: tab.id }, func: findMedia })
    for (const url of new Set(result.map(webLink))) if (url) addMedia(url)
  } catch { /* Chrome restricts injection on some pages. */ }
}
if (!get('list').childElementCount) get('list').textContent = text('empty')
