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
