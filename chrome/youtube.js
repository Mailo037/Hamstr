// Recognize YouTube pages separately so Chrome never saves their HTML as a video.
export function youtubeId(value) {
  const url = new URL(value)
  const host = url.hostname.replace(/^(www|m|music)\./, '')
  const [, route, part] = url.pathname.split('/')
  let id
  if (host === 'youtu.be') id = route
  else if (host === 'youtube.com' || host === 'youtube-nocookie.com') {
    if (route === 'watch') id = url.searchParams.get('v')
    else if (['shorts', 'embed', 'live', 'v'].includes(route)) id = part
  } else return undefined
  return /^[\w-]{11}$/.test(id || '') ? id : null
}

export function selectTracks(player, id) {
  const details = player.videoDetails
  if (player.playabilityStatus?.status !== 'OK' || details?.videoId !== id ||
      details.isLive || player.streamingData?.drmFamilies?.length) return null
  const tracks = (player.streamingData?.adaptiveFormats || []).filter(track => {
    if (!track.url || track.drmFamilies?.length || track.drmTrackType ||
        !Number.isSafeInteger(+track.contentLength) || +track.contentLength <= 0) return false
    const url = new URL(track.url)
    return url.protocol === 'https:' && url.hostname.endsWith('.googlevideo.com') &&
      !url.port && !url.username && !url.password && url.pathname === '/videoplayback'
  })
  const audio = tracks.filter(t => t.mimeType?.startsWith('audio/mp4') && t.mimeType.includes('mp4a'))
    .sort((a, b) => Number(!!b.audioTrack?.audioIsDefault) - Number(!!a.audioTrack?.audioIsDefault)
      || b.bitrate - a.bitrate)[0]
  const videos = tracks.filter(t => t.mimeType?.startsWith('video/mp4') && t.mimeType.includes('avc1'))
    .sort((a, b) => b.height - a.height || b.bitrate - a.bitrate)
  if (!audio || !videos.length) return null
  return { title: details.title || id, audio, videos }
}

// YouTube refuses the media of some fresh sessions after the first megabyte, on every track
// at once. The last bytes of a track tell before a save starts.
async function playable({ audio }) {
  const size = Number(audio.contentLength)
  const response = await fetch(audio.url, {
    credentials: 'omit', redirect: 'error', signal: AbortSignal.timeout(15000),
    headers: { Range: 'bytes=' + Math.max(0, size - 64) + '-' + (size - 1) }
  })
  await response.arrayBuffer()
  return response.status === 206
}

export async function resolveVideo(id) {
  if (!/^[\w-]{11}$/.test(id)) return null
  // Another anonymous session usually gets links that work.
  for (let attempt = 0; attempt < 5; attempt++) {
    const tracks = await resolveOnce(id)
    if (!tracks || await playable(tracks)) return tracks
  }
  throw Error('YouTube refused the media')
}

async function resolveOnce(id) {
  // The regular watch page often exposes only a streaming manifest. Request
  // individual public MP4 tracks from the player, with no account credentials.
  const page = await fetch('https://www.youtube.com/watch?v=' + id, {
    credentials: 'omit', redirect: 'error', signal: AbortSignal.timeout(15000)
  })
  if (!page.ok) throw Error()
  const visitorData = (await page.text()).match(/"visitorData":"([A-Za-z0-9_%=-]+)"/)?.[1]
  if (!visitorData) return null
  const client = {
    visitorData,
    clientName: 'VISIONOS', clientVersion: '1.02', deviceMake: 'Apple', deviceModel: 'RealityDevice17,1',
    osName: 'visionOS', osVersion: '26.5.23O471', hl: 'en'
  }
  const response = await fetch('https://www.youtube.com/youtubei/v1/player?prettyPrint=false', {
    method: 'POST', credentials: 'omit', redirect: 'error', signal: AbortSignal.timeout(15000),
    headers: { 'Content-Type': 'application/json', 'X-Goog-Visitor-Id': visitorData },
    body: JSON.stringify({ videoId: id, context: { client } })
  })
  if (!response.ok) throw Error()
  return selectTracks(await response.json(), id)
}
