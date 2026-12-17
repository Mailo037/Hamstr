Mediabunny 1.66.8 by Vanilagy and contributors, distributed under MPL 2.0.
Source for this version: https://registry.npmjs.org/mediabunny/-/mediabunny-1.66.8.tgz
License included in mediabunny.LICENSE. No source modifications.

To reproduce the browser bundle in an empty directory:
npm install --ignore-scripts mediabunny@1.66.8 esbuild@0.28.2
echo "export {CustomSource,EncodedAudioPacketSource,EncodedPacketSink,EncodedVideoPacketSource,Input,MP4,Mp4OutputFormat,Output,StreamTarget} from 'mediabunny'" | npx esbuild --bundle --format=esm --minify --platform=browser --outfile=mediabunny.js
