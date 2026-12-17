import {
  CustomSource, EncodedAudioPacketSource, EncodedPacketSink, EncodedVideoPacketSource,
  Input, MP4, Mp4OutputFormat, Output, StreamTarget
} from './vendor/mediabunny.js'

// Fetch bounded ranges. Reject missing or truncated bytes before writing a corrupt movie.
function inputFor(track, signal) {
  const size = Number(track.contentLength)
  const source = new CustomSource({
    getSize: () => size,
    prefetchProfile: 'network',
    async read(start, end) {
      signal.throwIfAborted()
      const response = await fetch(track.url, {
        credentials: 'omit', redirect: 'error', signal: AbortSignal.any([signal, AbortSignal.timeout(60000)]),
        headers: { Range: 'bytes=' + start + '-' + (end - 1) }
      })
      if (response.status !== 206 ||
          response.headers.get('Content-Range') !== 'bytes ' + start + '-' + (end - 1) + '/' + size) {
        throw Error('Invalid media range')
      }
      const bytes = new Uint8Array(await response.arrayBuffer())
      if (bytes.length !== end - start) throw Error('Incomplete media')
      return bytes
    }
  })
  return new Input({ source, formats: [MP4] })
}

export async function saveVideo(video, audio, file, signal, progress) {
  const pending = new AbortController()
  signal = AbortSignal.any([signal, pending.signal])
  const videoInput = inputFor(video, signal)
  const audioInput = inputFor(audio, signal)
  // Only close the actual file after both tracks and the MP4 index are complete.
  const target = new StreamTarget(new WritableStream({ write: chunk => file.write(chunk) }),
    { chunked: true, chunkSize: 2 * 1024 * 1024 })
  const output = new Output({ format: new Mp4OutputFormat({ fastStart: false }), target })
  try {
    const [picture, sound] = await Promise.all([videoInput.getPrimaryVideoTrack(), audioInput.getPrimaryAudioTrack()])
    if (!picture || !sound) throw Error('Missing media track')
    const frames = new EncodedVideoPacketSource('avc')
    const samples = new EncodedAudioPacketSource('aac')
    output.addVideoTrack(frames)
    output.addAudioTrack(samples)
    await output.start()
    let processed = 0
    const total = Number(video.contentLength) + Number(audio.contentLength)
    async function copy(track, destination) {
      const decoderConfig = await track.getDecoderConfig()
      let first = true
      for await (const packet of new EncodedPacketSink(track).packets()) {
        signal.throwIfAborted()
        await destination.add(packet, first ? { decoderConfig } : undefined)
        first = false
        processed += packet.data.byteLength
        progress(Math.min(99, Math.floor(100 * processed / total)))
      }
      if (first) throw Error('Empty media track')
      destination.close()
    }
    await Promise.all([copy(picture, frames), copy(sound, samples)])
    signal.throwIfAborted()
    await output.finalize()
    signal.throwIfAborted()
    await file.close()
    progress(100)
  } catch (error) {
    await file.abort().catch(() => {})
    await output.cancel().catch(() => {})
    throw error
  } finally {
    pending.abort()
    videoInput.dispose()
    audioInput.dispose()
  }
}
