# Roomtone

Open Roomtone.html in a JavaScript-capable browser on both devices. For phones that only preview HTML or restrict microphone access, serve the same file over HTTPS before disconnecting. Keep the pages open. No server is needed for the transfer. Open the instructions at the bottom for the two-phone experiment.

The sender chooses a QR code (500 UTF-8 bytes) or audible tones (48 bytes). The other person chooses Receive and supplies a QR photo or starts a 15-second microphone session. Reply swaps roles. Messages are public and unauthenticated. Use only agreed test phrases. Photo and keyboard apps may retain content. This is experimental and unsuitable for emergencies.

## Build
With Node.js and npm, run `npm ci` then `node build.js`. The output is Roomtone.html. page.html contains the UI, modem.js contains the audio codec. The only bundled libraries are qrcode-generator and jsQR. Their licenses are embedded. Terser is a build tool.

## Check
Run `node sound-test.js` for synthetic round trips. This does not test real microphones or speakers. The audio uses Web Audio ScriptProcessorNode, a deprecated API that may be absent on some browsers. Use a quiet space, leave the screen on, and switch off audio routing to headphones. For a field trial compare ten fresh short codes in each direction at 1 m, 3 m, then across an open doorway. Count exact matches within 15 seconds and record how many retries were needed. No Bluetooth or automatic discovery is implemented.
