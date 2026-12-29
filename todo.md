# Vision triage

- [ ] Include optional camera access to estimate the user's eye-to-screen distance during the near-vision exercise.
  - Show guidance for the current 40–50 cm target: move closer, move farther away, or hold steady. Use a manual guide when permission is declined, the camera is unavailable, or the estimate is unreliable.
  - Prefer front-facing depth data where available (e.g. [Apple TrueDepth](https://developer.apple.com/documentation/avfoundation/streaming-depth-data-from-the-truedepth-camera)). On ordinary webcams, evaluate a calibrated estimate rather than assuming a universal face size. Validate against a ruler across devices, lighting conditions and glasses before showing distances.
  - Request permission only after opt-in. Process frames on device; never save, upload or log images or facial landmarks. Stop capture on exit, backgrounding or cancellation.
  - Use distance for positioning guidance only, not diagnosis, identity verification or certificate eligibility.

# Android release diagnostics

- [ ] Check native debug symbol coverage before the next Google Play release.
  Inspect AndroidX Graphics Path and DataStore for stripped libraries. Obtain
  matching symbols for each shipped ABI and ELF build ID where available.
  Verify Play accepts the symbols for the release, or document which libraries
  remain unsupported. The R8 mapping does not cover native crashes.
