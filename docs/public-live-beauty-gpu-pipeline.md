# Public Live GPU Beauty Pipeline

Status: implementation preparation; no beauty effect is enabled in production code yet.

## Current BAK LIVE camera path

- `PublicLiveActivity.startHost()` creates the public stream, then calls `connect(..., host = true)`.
- `connect()` currently calls `localParticipant.setCameraEnabled(true)`, which lets LiveKit create and publish its default camera track.
- The pre-live CameraX `PreviewView` is a separate preview path. Its `FILL_CENTER` scale type only affects that preview; it does not process the frames published to LiveKit.
- The host's local LiveKit renderer is mirrored with `showVideo(localTrack, true)`; remote renderers use `showVideo(track, false)`.

## Verified LiveKit 2.30.0 extension point

The SDK source at tag `v2.30.0` exposes `LocalParticipant.createVideoTrack(..., videoProcessor)`. Its `VideoProcessor` is attached before frames are published. The camera track must be created and published explicitly before relying on `setCameraEnabled`, otherwise the SDK may create its own default camera track and compete for the camera session.

## GPUPixel Android integration constraints

- The Android port is a separate Gradle Android library with a native CMake build; it is not a simple Maven dependency.
- Its sample uses an EGL/OpenGL rendering context and raw RGBA callbacks.
- The current README marks I420 output as planned, while RGBA output is supported.
- A production adapter therefore needs an explicitly managed GL context, frame conversion or texture interop, bounded frame queues, timestamp/rotation preservation, and deterministic resource cleanup.
- A CPU Bitmap conversion for every frame is not acceptable for the live path because it risks latency, heat, and battery drain.

## Required implementation sequence

1. Integrate and build the pinned GPUPixel Android source for the app's supported ABIs and toolchain.
2. Implement a LiveKit 2.30.0 `VideoProcessor` adapter using a bounded asynchronous GPU pipeline; preserve the original frame when effects are disabled or processing misses its deadline.
3. Feed the processed output into the published LiveKit track and use that same track for local host preview so host and viewers see identical pixels.
4. Add controls for smoothing, whitening, face slimming, eye enlargement, and makeup only after the frame pipeline is working.
5. Verify front/back camera rotation, mirroring, portrait/landscape crop, frame pacing, memory lifecycle, and thermal behavior on a mid-range Android device.

## Safety gates

- Do not enable a preview-only beauty effect.
- Do not replace the current camera publisher until the custom track is proven to publish and clean up correctly.
- Do not advertise beauty controls as functional until remote viewers confirm the effect.
- Keep this work isolated on `feature/public-live-beauty-gpu-pipeline` until Android CI and device validation pass.
## Follow-up source inspection (2026-12-06)

- The app's current connect() path is confirmed to call setCameraEnabled(true) and then obtain the default camera publication. A custom processor cannot be attached to that already-created default track; the host path must explicitly create, start, and publish a processed camera track instead.
- LiveKit's Android processor model forwards VideoFrame objects through a VideoSink. A frame buffer may be a TextureBuffer (OES/RGB texture) or I420. Texture buffers carry both a texture id and a sampling transform matrix; any GPU processor must honor both and preserve rotation/timestamp and reference-count ownership.
- LiveKit's own virtual-background processor demonstrates a supported GPU output pattern using a shared EglBase context, SurfaceTextureHelper, an EGL renderer and a sink receiving processed frames. This is a useful integration reference, not a drop-in beauty processor.
- GPUPixel's documented raw-data input accepts RGBA/BGRA only. Its raw-data output returns RGBA/I420 bytes. The public input/output documentation explicitly requires converting YUV to RGBA before raw input. That route is not a zero-copy WebRTC texture path.
- Therefore, the current GPUPixel Android raw callback adapter is not approved for live publishing: it would require texture readback / CPU pixel transfer or a separate native GL interop implementation. No such direct TextureBuffer/OES input and WebRTC-compatible texture output adapter has been verified in the inspected Android port.
- The PublicLiveActivity host and viewer renderers are separate consumers of the same published track. Once a custom track exists, local preview should render that track (rather than a second CameraX preview) so the host sees the same processed frames as remote viewers. The current setMirror(true) is a renderer presentation choice and should not be mistaken for a change to outgoing frame pixels.

## Decision after follow-up inspection

Do not add a speculative Kotlin VideoProcessor or wire GPUPixel raw callbacks into the publisher. The next implementation prerequisite is a native EGL/OpenGL bridge that accepts the incoming WebRTC OES/RGB texture plus transform matrix, runs the beauty filters on the same/shared GL context, and returns a reference-counted WebRTC-compatible texture buffer without per-frame RGBA readback. If that bridge cannot be implemented and tested against the pinned LiveKit WebRTC fork, select a beauty engine that exposes a documented WebRTC texture processor instead of weakening the live path with CPU copies.
## LiveKit v2.30.0 API verification — publishing lifecycle

Source checked directly at LiveKit Android tag v2.30.0:

- `LocalParticipant.createVideoTrack(name, options, videoProcessor)` creates a camera-backed `LocalVideoTrack` and attaches the processor.
- `LocalParticipant.publishVideoTrack(track)` is the explicit publication API. The documented warning is important: publish the custom camera track before calling `setCameraEnabled`, or LiveKit may create a competing default camera capturer.
- `LocalVideoTrack.start()` and `startCapture()` are separate lifecycle operations; `stopCapture()`, `stop()`, and `dispose()` must be handled on leave/failure. The processor also needs deterministic cleanup.
- `VideoProcessor` is a `VideoSink`/processor pipeline with `onCapturerStarted`, `onCapturerStopped`, `onFrameCaptured`, and `setSink`. `ChainVideoProcessor` shows the intended sink-forwarding pattern.
- LiveKit's `VirtualBackgroundVideoProcessor` proves the SDK's GPU route can use the SDK's `EglBase`, `SurfaceTextureHelper`, `EglRenderer`, and a sink to send processed frames back into the publishing pipeline. It also shows frame retain/release and serialized processing are essential.

## Consequence for BAK LIVE integration

The host connection currently connects, enables microphone, then calls `setCameraEnabled(true)` and reads the default publication. A safe custom-track migration must replace that camera-enable block as one atomic lifecycle: create the custom track with processor, start it, publish it, then attach the same track to the host renderer. The camera toggle must mute/unmute that publication rather than invoking the default camera path. Leave/error handling must stop capture and dispose processor/track. Viewer behavior remains subscription to the same published CAMERA source.

Do not implement this migration until the native GPU processor can be compiled and exercised. The inspected LiveKit background processor uses an intermediate `SurfaceTexture`/EGL render route and demonstrates the correct SDK primitives, but it does not provide beauty filters or prove GPUPixel interop. A GPU processor implementation still needs to preserve input transform, frame rotation/timestamp, and reference-count ownership.
