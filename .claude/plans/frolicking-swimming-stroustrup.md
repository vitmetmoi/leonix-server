# Context

The security audit found three production-impacting weaknesses in FFmpeg-backed media processing: the OS command runner stores all FFmpeg output in an unbounded `ByteArrayOutputStream`; user-controlled clip/segment lists can create unbounded sequential FFmpeg work and concurrent requests; and public render services accept local `/uploads/...` paths without proving that the current user owns the referenced asset or job. The goal is to bound resource use and prevent cross-user local media processing while preserving supported external media URLs and the existing public music catalog behavior.

# Recommended approach

1. **Bound FFmpeg process output and concurrency in `FfmpegMediaService`.**
   - Replace the unbounded process-output buffer with a fixed-size tail buffer (for example, 64 KiB) that continues draining the child process so FFmpeg cannot block on a full pipe while JVM memory remains bounded.
   - Preserve the diagnostic tail used by existing error messages.
   - Add a configurable semaphore for concurrent OS commands, defaulting to 2. Acquire before starting a process, return a controlled busy result when the wait budget expires, and always release in `finally`.
   - Keep the existing package-private constructor used by unit tests, delegating to conservative defaults; add the production configuration values to `application.yml` (`max-clips`, `max-total-duration-seconds`, `max-concurrent-jobs`).

2. **Enforce aggregate workload limits at every user-driven FFmpeg boundary.**
   - In `FfmpegMediaService`, reject more than 32 clips/segments and more than 600 seconds of aggregate timeline/media duration before or during processing for `renderAiEditorTimeline`, `stitchClipsToFile`, `renderDubbedVideo`, and `exportConcatenatedVideo`.
   - Cap list-based audio inputs used by short-video and dialogue/concat paths through the same configured clip limit.
   - Check clip count immediately before downloads/probes; accumulate inspected durations and fail before spawning additional FFmpeg commands when the duration budget is exceeded.
   - Add an early segment-count and duration validation in `DubbingService` before TTS synthesis, so a large request cannot spend provider/credit work before FFmpeg rejects it.
   - Preserve existing minimum requirements and error style, returning clear `IllegalArgumentException`/`MixOutcome.fail` messages.

3. **Centralize ownership checks for local media URLs.**
   - Add a small `MediaOwnershipService` under the upload/library feature that recognizes local upload URLs via `PublicMediaUrlResolver`, canonicalizes the relative upload path, and checks whether the path is referenced by a `MediaAsset` or completed/owned `AiJob` for the current user.
   - Add repository existence queries for user-scoped asset URLs and job output URLs. Include both `/uploads/...` and `/api/uploads/...` forms plus the configured public URL form when canonicalizing.
   - Treat non-local HTTPS URLs as external inputs and leave their existing host validation in `FfmpegMediaService` intact. Explicitly allow the known public `/uploads/music/...` catalog cache so normal music selection does not break; do not allow arbitrary local upload paths.
   - Reject local paths that cannot be resolved under the configured upload root, are not owned by the current user, or are not represented by an owned asset/job.

4. **Apply ownership checks at public render service entry points.**
   - Inject the ownership service into `DubbingService`, `AiEditorService`, and `FreeMediaToolsService`.
   - Before expensive work, validate the dubbing source URL, every AI Editor source-media URL, and every stitch clip URL. Validate local music URLs through the same policy/public-catalog exception; generated voice/audio URLs created internally are not treated as caller-provided source paths.
   - Keep the existing user-scoped AI Editor project and job behavior, but ensure a caller cannot use a URL from another user's upload/job as an FFmpeg input.

5. **Add focused regression tests.**
   - Extend `FfmpegMediaServiceTest` for tail-buffer truncation, clip-count rejection, aggregate-duration rejection, and the concurrent command-slot behavior using the injectable command runner.
   - Add ownership-service tests covering owned asset URL, owned job output URL, another user's URL, unresolved/traversal local URL, `/api/uploads` normalization, and the public music-cache exception.
   - Update `DubbingServiceTest` and `FreeMediaToolsTest` (and add an AI Editor service test if needed) to prove cross-user local URLs are rejected before FFmpeg/TTS invocation and owned URLs remain allowed.
   - Keep existing rendering behavior tests passing.

# Critical files

- `src/main/java/com/example/myapp/features/generator/FfmpegMediaService.java`
- `src/main/java/com/example/myapp/features/dubbing/DubbingService.java`
- `src/main/java/com/example/myapp/features/aieditor/AiEditorService.java`
- `src/main/java/com/example/myapp/features/tools/FreeMediaToolsService.java`
- New `src/main/java/com/example/myapp/features/upload/MediaOwnershipService.java`
- `src/main/java/com/example/myapp/features/library/MediaAssetRepository.java`
- `src/main/java/com/example/myapp/features/generator/AiJobRepository.java`
- `src/main/resources/application.yml`
- `src/test/java/com/example/myapp/features/generator/FfmpegMediaServiceTest.java`
- `src/test/java/com/example/myapp/features/dubbing/DubbingServiceTest.java`
- `src/test/java/com/example/myapp/features/tools/FreeMediaToolsTest.java`

# Verification

1. Run the focused FFmpeg, ownership, dubbing, AI Editor, and stitch tests.
2. Run the full test suite if practical.
3. Run `gradle compileJava` from the `server` directory as required by `AGENTS.md`.
4. Confirm tests specifically demonstrate: bounded diagnostics, rejected over-limit workloads, owned local media success, cross-user local media rejection, and unchanged handling of permitted external URLs/public catalog music.
