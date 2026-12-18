# FotoStudio Pro+ — Roadmap & Release Acceptance Criteria

Last updated: 2026-12-19  
Project repository: `agisopisial-glitch/FotoStudio-Pro.`

This document is the project’s working release standard and historical baseline. A version number or successful APK build alone does **not** mean a release is production-ready.

## Current project baseline

- Latest recorded development build: **2.0.52 / Build #52**.
- Build #52 includes the minimalist three-pencil/photo launcher icon and Android manifest changes.
- Build #52 workflow was last observed as **in progress**; its final result and installable artifact have not yet been verified.
- Earlier build history includes #44–#51. Build #51 recorded the Classic Blue visual direction and syntax corrections.
- Existing project is an Android WebView-based photo editor. Feature claims must be verified on a real Android device before being marked passed.
- Release signing configuration exists. Do not regenerate or expose signing credentials.

## Product principles

1. Keep the editor compact and preview-first. The photo preview should remain visible while editing; avoid long scrolling and crowded controls.
2. Keep the established dark Classic Blue visual direction.
3. Keep settings accessible from the three-dot menu, with clear sections for Tampilan, Preferensi, Editor, Ekspor, Penyimpanan, and Tentang.
4. Never mark a feature complete based only on its button or UI being visible.
5. Preserve a known-good build and avoid bundling unrelated changes into one release.

## Release acceptance criteria

A release candidate must pass every applicable P0 item. Record device, Android version, build number, result, and evidence for each test.

### P0 — Release blockers

- [ ] **Build integrity:** clean GitHub Actions build; no failed workflow steps; APK installs and launches.
- [ ] **Startup stability:** no crash, blank screen, frozen UI, or blocking JavaScript error during normal launch.
- [ ] **Photo import:** import from device gallery/files works; cancel is safe; unsupported or corrupt files produce a useful message.
- [ ] **Editing preview:** selected image appears correctly; preview updates when adjustments or looks are changed.
- [ ] **Core controls:** every visible primary action responds; no dead buttons, broken tabs, or inaccessible controls.
- [ ] **Film looks / filters:** selecting, switching, and resetting looks works; preview reflects the selected look.
- [ ] **Adjustments:** exposure/brightness, contrast, saturation, temperature/tint and other exposed controls update predictably; reset restores defaults.
- [ ] **Crop and transform:** crop, rotate, and flip work without corrupting the image or losing orientation unexpectedly.
- [ ] **Export:** JPG and PNG options that are exposed in the UI produce valid, viewable files; chosen quality/settings are respected where applicable.
- [ ] **Save location and feedback:** user can find the exported file; success and failure are communicated clearly.
- [ ] **Settings:** three-dot menu opens; all listed settings sections open; preference changes persist after app restart where expected.
- [ ] **Layout:** editor remains usable on the target phone; preview is not pushed off-screen by controls; no essential action requires excessive scrolling.
- [ ] **Regression:** importing, editing, exporting, reopening, and returning to the editor work in one complete end-to-end session.

### P1 — Strongly recommended before public launch

- [ ] Test on at least two Android screen sizes and more than one Android version where available.
- [ ] Test small, large, portrait, and landscape source images.
- [ ] Test low-storage conditions and graceful handling of permission denial.
- [ ] Check memory use and responsiveness with large photos; avoid out-of-memory crashes.
- [ ] Confirm exported image dimensions, orientation, and visual quality.
- [ ] Verify project save/restore and batch export if those features are presented as supported.
- [ ] Review accessibility: readable contrast, touch target size, labels, and understandable error messages.
- [ ] Add a privacy policy and clearly document whether images stay on-device or are sent to a service.
- [ ] Complete app icon, screenshots, store description, support contact, and Play Console declarations.

### P2 — Post-launch quality improvements

- [ ] Automated smoke tests for launch, import, core edit, and export.
- [ ] Crash/error reporting with appropriate privacy safeguards.
- [ ] Performance profiling and battery/storage checks.
- [ ] More robust undo/redo and recovery from interrupted editing.
- [ ] Localization and accessibility refinements based on feedback.

## Tahap 3 — Professional Editing Workspace (active)

Scope is split into verifiable increments so existing tools are not rebuilt unnecessarily:

- [x] Audit existing implementation: RGB curves, HSL mixer, color grading, blend modes, object layers, and `.fsp` project import/export already exist in some form.
- [x] Stage 3A foundation: replace partial JSON undo/redo snapshots with complete in-memory editor-state snapshots, including source image reference and dimensions, layers and stroke points, adjustment objects, tone/HSL/curves, grading, LUT reference, effects, and geometry state. Restore also synchronizes visible controls.
- [ ] Stage 3B: true per-layer masks with editable brush strokes, invert/disable, persistence in `.fsp`, and correct rendering.
- [ ] Stage 3C: non-destructive adjustment layers with per-layer parameters and blend/opacity controls.
- [ ] Stage 3D: improve project serialization/versioning and verify save → close → reopen round-trip.
- [ ] Stage 3E: device QA for history, masks, adjustment layers, project recovery, and performance on large images.

Stage 3A code commit: `56847f5344262ef8a17e8ffeb76b96930f387b00`. JavaScript syntax compilation passed. Runtime behavior still requires preview/device testing; no Stage 3 feature is considered user-verified until tested.

## Roadmap and exit gates

### Phase 0 — Stabilize the foundation
**Goal:** establish a reliable baseline before adding more features.

Tasks:
- Verify Build #52 result and inspect the final APK.
- Confirm the launcher icon and manifest changes did not remove required permissions, metadata, or app configuration.
- Install the APK on the target Android phone and verify launch.
- Keep the Classic Blue UI and three-dot settings menu intact.

Exit gate: build succeeds, installs, launches, and existing navigation/settings remain accessible.

### Phase 1 — Core editing reliability
**Goal:** make the essential editing journey dependable.

Tasks:
- Verify photo import and cancellation.
- Verify preview rendering and responsive adjustments.
- Verify film looks, reset, crop, rotate, and flip.
- Verify export to the formats actually offered by the UI.
- Fix dead controls and JavaScript/runtime errors before adding features.

Exit gate: complete import → edit → export flow passes repeatedly on a real device.

### Phase 2 — UX polish and device compatibility
**Goal:** make the app comfortable for everyday use.

Tasks:
- Preserve a visible, useful photo preview.
- Reduce unnecessary scrolling and group secondary tools logically.
- Verify settings persistence and understandable labels.
- Test different image sizes, screen sizes, permissions, and storage conditions.

Exit gate: P0 and relevant P1 usability checks pass on the target phone and at least one additional test configuration where available.

### Phase 3 — Release candidate and beta
**Goal:** validate a frozen candidate rather than continuously changing the app.

Tasks:
- Freeze features; accept only blocker fixes.
- Run the full acceptance checklist and record evidence.
- Produce a signed release candidate and verify its install/export behavior.
- Collect feedback from a small group of testers and triage defects.

Exit gate: no known P0 defects; P1 risks documented with a decision to fix or defer.

### Phase 4 — Public release
**Goal:** prepare a compliant, supportable Play Store release.

Tasks:
- Prepare Android App Bundle (AAB), store listing, screenshots, privacy policy, and support details.
- Complete Play Console testing requirements and declarations.
- Submit for Google Play review.
- Monitor early feedback and prioritize crashes/data-loss issues.

Exit gate: Google Play approval and a verified public listing. A local APK build alone does not satisfy this gate.

### Phase 5 — Maintenance
**Goal:** keep the app reliable after launch.

Tasks:
- Triage crash reports and user feedback.
- Fix security, data-loss, and crash issues first.
- Ship small, focused updates with regression testing.
- Revisit deferred P1/P2 items based on real usage.

## Versioning policy

- **Build number** increments for every CI build.
- **Patch** version (for example 1.0.1) is for bug fixes and small stability changes.
- **Minor** version (1.1) is for backward-compatible feature additions.
- **Major** version (2.0) is for substantial product or compatibility changes.
- Development builds may use 0.x or a clearly marked build suffix. Do not call a build “final” merely because its number is high.
- The first public release is **1.0.0** only when the release gates above are met. If the current 2.0.x numbering is retained, document that it is the app’s development lineage and do not imply Play Store readiness.

## Historical decision log

| Date | Build / version | Recorded change or decision | Verification status |
|---|---|---|---|
| 2026-12-19 | 2.0.52 / #52 | Added minimalist three-pencil/photo launcher icon and updated Android manifest. | Workflow was in progress at last check; APK and on-device behavior pending verification. |
| 2026-12-19 | 2.0.51 / #51 | Recorded Classic Blue visual direction and JavaScript/markup syntax corrections. | Build reported successful; full device acceptance not established. |
| 2026-12-19 | #50 | Settings categories and preference hooks recorded. | Build reported successful; full device acceptance not established. |
| 2026-12-19 | #48–#49 | Syntax corrections and subsequent build iterations. | Builds reported successful; full device acceptance not established. |
| Earlier | #44–#46 | Editor navigation/import adjustments and settings menu work. | Some user-reported functionality issues remained; not considered release acceptance. |

## Test record template

For each test session, append a dated entry with:
- Build/version and commit SHA:
- Device model / Android version:
- Test case:
- Steps performed:
- Expected result:
- Actual result:
- Pass / Fail / Blocked:
- Evidence (screenshot, log, or artifact link):
- Follow-up issue / fix commit:

**Release rule:** do not mark a checklist item passed without an actual test result. Do not mark the app production-ready until all P0 items pass and the release-candidate and Play Store gates are satisfied.
