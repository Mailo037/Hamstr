import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createHash } from 'node:crypto'
import { download, findMedia, webLink } from '../chrome/download.js'

const read = path => readFileSync(new URL('../' + path, import.meta.url), 'utf8')
const link = 'https://example.org/a.mp4?token=123&x=abc'

test('unpacked extension ID matches the desktop origin', () => {
  const manifest = JSON.parse(read('chrome/manifest.json'))
  const id = createHash('sha256').update(Buffer.from(manifest.key, 'base64')).digest('hex')
    .slice(0, 32).replace(/./g, digit => String.fromCharCode(97 + parseInt(digit, 16)))
  assert.ok(read('desktop/src/main/kotlin/app/hamstr/desktop/ChromeBridge.kt').includes('chrome-extension://' + id))
})

test('standalone uses the Chrome download manager without contacting the app', async () => {
  const calls = []
  globalThis.chrome = { downloads: { download: options => calls.push(options) } }
  globalThis.fetch = () => assert.fail('Unexpected request')
  for (const bad of ['file:///private', 'blob:https://example.org/a', 'javascript:void(0)', 'https://user:pass@host/'])
    assert.equal(await download('chrome', bad), 'invalid')
  assert.equal(await download('chrome', 'https://example.org/a.m3u8?q=1'), 'stream')
  assert.equal(await download('chrome', link), 'started')
  assert.deepEqual(calls, [{ url: link }])
})

test('app checks availability before sending a URL and never retries a submission', async () => {
  const calls = []
  globalThis.fetch = async (url, options) => {
    calls.push([url, options.body])
    return new Response(null, { status: 204, headers: { 'X-Hamstr': '1' } })
  }
  assert.equal(await download('app', link), 'queued')
  assert.deepEqual(calls, [['http://127.0.0.1:47614/ping', ''], ['http://127.0.0.1:47614/download', link]])
  globalThis.fetch = async () => new Response(null, { status: 204 })
  assert.equal(await download('app', link), 'offline')
  let count = 0
  globalThis.fetch = async () => new Response(null, { status: ++count === 1 ? 204 : 500, headers: { 'X-Hamstr': '1' } })
  assert.equal(await download('app', link), 'unconfirmed')
  assert.equal(count, 2)
})

test('media extraction keeps signed URLs, skips page links and removes duplicates', () => {
  globalThis.document = { querySelectorAll: () => [
    { currentSrc: link, src: link }, { src: 'blob:https://example.org/video' },
    { tagName: 'A', hasAttribute: () => false, pathname: '/article', href: 'https://example.org/article' },
    { tagName: 'A', hasAttribute: () => true, href: 'https://example.org/get?id=2' }
  ] }
  assert.deepEqual(findMedia().map(webLink).filter(Boolean), [link, 'https://example.org/get?id=2'])
})

test('YouTube links open the local MP4 picker, never an HTML download', async () => {
  const tabs = []
  globalThis.chrome = {
    runtime: { getURL: name => 'chrome-extension://test/' + name },
    tabs: { create: ({ url }) => tabs.push(url) }
  }
  for (const url of [
    'https://www.youtube.com/watch?v=aqz-KE-bpKQ&list=abc',
    'https://youtu.be/aqz-KE-bpKQ?t=10',
    'https://m.youtube.com/shorts/aqz-KE-bpKQ',
    'https://www.youtube-nocookie.com/embed/aqz-KE-bpKQ'
  ]) assert.equal(await download('chrome', url), 'opened')
  assert.deepEqual(tabs, Array(4).fill('chrome-extension://test/video.html#aqz-KE-bpKQ'))
  assert.equal(await download('chrome', 'https://youtube.com/watch?v=bad'), 'videoLink')
  assert.equal(await download('chrome', 'https://youtube.com/playlist?list=x'), 'videoLink')
})

test('only matching public MP4 tracks on the media host qualify', async () => {
  const { selectTracks, youtubeId } = await import('../chrome/youtube.js')
  const id = 'aqz-KE-bpKQ'
  assert.equal(youtubeId('https://youtube.com.example.org/watch?v=' + id), undefined)
  const video = { url: 'https://cdn.googlevideo.com/videoplayback', mimeType: 'video/mp4; codecs="avc1"', contentLength: '120', height: 360 }
  const audio = { ...video, mimeType: 'audio/mp4; codecs="mp4a"', audioTrack: { audioIsDefault: true } }
  const player = {
    videoDetails: { videoId: id }, playabilityStatus: { status: 'OK' },
    streamingData: { adaptiveFormats: [
      video, audio, { ...video, height: 720 }, { ...video, drmFamilies: ['example'] },
      { ...video, url: 'https://cdn.googlevideo.com.example.org/videoplayback' },
      { ...video, url: undefined }, { ...audio, audioTrack: {}, bitrate: 500000 }
    ] }
  }
  const tracks = selectTracks(player, id)
  assert.deepEqual(tracks.videos.map(t => t.height), [720, 360])
  assert.equal(tracks.audio, audio)
  assert.equal(selectTracks(player, 'other'), null)
  player.videoDetails.isLive = true
  assert.equal(selectTracks(player, id), null)
  player.videoDetails.isLive = false
  player.playabilityStatus.status = 'LOGIN_REQUIRED'
  assert.equal(selectTracks(player, id), null)
})

test('a session whose media is refused is replaced by a fresh one', async () => {
  const { resolveVideo } = await import('../chrome/youtube.js')
  const id = 'aqz-KE-bpKQ'
  const track = mimeType => ({ url: 'https://cdn.googlevideo.com/videoplayback', mimeType, contentLength: '5000000', height: 360 })
  let players = 0, refused = 2
  globalThis.fetch = async (url, options) => {
    if (url.includes('/watch')) return new Response('"visitorData":"abc"')
    if (url.includes('/player')) {
      players++
      return Response.json({ videoDetails: { videoId: id }, playabilityStatus: { status: 'OK' },
        streamingData: { adaptiveFormats: [track('video/mp4; codecs="avc1"'), track('audio/mp4; codecs="mp4a"')] } })
    }
    assert.equal(options.headers.Range, 'bytes=4999936-4999999')
    return new Response(null, { status: refused-- > 0 ? 403 : 206 })
  }
  assert.ok(await resolveVideo(id))
  assert.equal(players, 3)
  players = 0
  refused = Infinity
  await assert.rejects(resolveVideo(id), /refused/)
  assert.equal(players, 5)
})

test('incomplete media never commits a partial MP4', async () => {
  const { saveVideo } = await import('../chrome/mux.js')
  const track = { contentLength: '512', url: 'https://cdn.googlevideo.com/videoplayback' }
  globalThis.fetch = async () => new Response(null, { status: 403 })
  let aborted = false
  const file = { abort: async () => { aborted = true }, close: () => assert.fail('Unexpected commit') }
  await assert.rejects(saveVideo(track, track, file, new AbortController().signal, () => {}), /Invalid media range/)
  assert.equal(aborted, true)
})
