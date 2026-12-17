import { download } from './download.js'
import { youtubeId } from './youtube.js'

chrome.runtime.onInstalled.addListener(() => {
  for (const id of ['app', 'chrome']) {
    chrome.contextMenus.create({
      id, title: chrome.i18n.getMessage(id),
      contexts: id === 'app' ? ['page', 'link', 'audio', 'video'] : ['page', 'link', 'audio', 'video', 'image']
    })
  }
})

chrome.runtime.onMessage.addListener(({ target, url }, sender, reply) => {
  if (sender.url !== chrome.runtime.getURL('popup.html')) return
  download(target, url).then(reply)
  return true
})

chrome.contextMenus.onClicked.addListener(async (info, tab) => {
  const video = info.mediaType === 'video' && info.pageUrl && youtubeId(info.pageUrl)
  const result = await download(info.menuItemId, video ? info.pageUrl : info.srcUrl || info.linkUrl || info.pageUrl)
  const tabId = tab.id
  const ok = ['started', 'queued', 'opened'].includes(result)
  await chrome.action.setTitle({ tabId, title: chrome.i18n.getMessage(result) })
  await chrome.action.setBadgeBackgroundColor({ tabId, color: ok ? '#10b981' : '#f08080' })
  await chrome.action.setBadgeText({ tabId, text: ok ? '✓' : '!' })
})
