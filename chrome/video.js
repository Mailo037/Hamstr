import { resolveVideo } from './youtube.js'
import { saveVideo } from './mux.js'

const get = id => document.getElementById(id)
const text = key => chrome.i18n.getMessage(key)
const id = location.hash.slice(1)
const quality = get('quality')
const progress = get('progress')
const save = get('save')
const cancel = get('cancel')
const retry = get('retry')
document.documentElement.lang = 'en'
get('label').textContent = text('quality')
save.textContent = text('saveMp4')
cancel.textContent = text('cancel')
retry.textContent = text('retry')
retry.onclick = () => location.reload()

function message(key, style = '') {
  get('feedback').className = style
  get('feedback').textContent = text(key)
}

function failure(key) {
  progress.hidden = save.hidden = get('options').hidden = true
  retry.hidden = false
  message(key, 'error')
}

async function start({ title, videos, audio }) {
  const video = videos[quality.selectedIndex]
  save.disabled = quality.disabled = true
  let file
  try {
    const name = title.replace(/[\\/:*?"<>|\x00-\x1f]/g, '_').slice(0, 100).trim() || id
    const handle = await window.showSaveFilePicker({
      suggestedName: name + '.mp4',
      types: [{ description: 'MP4', accept: { 'video/mp4': ['.mp4'] } }]
    })
    file = await handle.createWritable()
  } catch (error) {
    save.disabled = quality.disabled = false
    if (error.name !== 'AbortError') message('fileError', 'error')
    return
  }
  const controller = new AbortController()
  cancel.onclick = () => controller.abort()
  save.hidden = true
  cancel.hidden = progress.hidden = false
  progress.value = 0
  message('keepOpen')
  try {
    await saveVideo(video, audio, file, controller.signal, percent => {
      if (progress.value === percent) return
      progress.value = percent
      document.title = percent + '% · Hamstr'
      get('feedback').textContent = percent + '% · ' + text('keepOpen')
    })
    message('saved', 'success')
  } catch (error) {
    console.error('Hamstr: saving failed', error)
    if (controller.signal.aborted) {
      save.hidden = save.disabled = quality.disabled = false
      progress.hidden = true
      message('cancelled')
    } else failure('transferError')
  } finally {
    cancel.hidden = true
    document.title = 'Hamstr · YouTube'
  }
}

async function load() {
  message('loading')
  const result = await resolveVideo(id)
  if (!result) return failure('unavailable')
  get('title').textContent = result.title
  for (const track of result.videos) {
    const size = Math.ceil((Number(track.contentLength) + Number(result.audio.contentLength)) / 1e6)
    quality.add(new Option(track.qualityLabel + ' · ~' + size + ' MB'))
  }
  save.onclick = () => start(result)
  progress.hidden = true
  get('options').hidden = save.hidden = false
  message('localMp4')
}
load().catch(error => {
  console.error('Hamstr: loading failed', error)
  failure('unavailable')
})
