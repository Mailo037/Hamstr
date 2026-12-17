import { youtubeId } from './youtube.js'

export function webLink(value) {
  try {
    const url = new URL(value)
    if (['http:', 'https:'].includes(url.protocol) && !url.username && !url.password) return url.href
  } catch { /* Invalid or empty link. */ }
}

export function playlist(url) {
  return /\.(m3u8?|mpd)$/i.test(new URL(url).pathname)
}

export async function desktop(path, body = '') {
  const response = await fetch('http://127.0.0.1:47614/' + path, {
    method: 'POST', headers: { 'X-Hamstr': '1' }, body,
    credentials: 'omit', redirect: 'error', signal: AbortSignal.timeout(3000)
  })
  if (response.status !== 204 || response.headers.get('X-Hamstr') !== '1') throw Error()
}

export async function download(target, value) {
  const url = webLink(value)
  if (!url) return 'invalid'
  if (target === 'chrome') {
    const id = youtubeId(url)
    if (id === null) return 'videoLink'
    if (id) {
      try {
        await chrome.tabs.create({ url: chrome.runtime.getURL('video.html') + '#' + id })
        return 'opened'
      } catch { return 'failed' }
    }
    if (playlist(url)) return 'stream'
    try {
      await chrome.downloads.download({ url })
      return 'started'
    } catch { return 'failed' }
  }
  try {
    await desktop('ping')
  } catch { return 'offline' }
  try {
    await desktop('download', url)
    return 'queued'
  } catch { return 'unconfirmed' }
}

// Chrome injects this function alone into the active page's isolated world.
export function findMedia() {
  const links = new Set()
  const file = /\.(mp4|webm|mov|mkv|m4v|mp3|wav|flac|ogg|opus|aac|m4a|m3u8?|mpd)$/i
  for (const el of document.querySelectorAll('video,audio,video source,audio source,a[href]')) {
    if (el.tagName === 'A') {
      if (el.hasAttribute('download') || file.test(el.pathname)) links.add(el.href)
    } else {
      if (el.currentSrc) links.add(el.currentSrc)
      if (el.src) links.add(el.src)
    }
    if (links.size >= 100) break
  }
  return [...links]
}
