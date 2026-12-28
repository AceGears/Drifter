DRIFTER — Premium Android Multimedia Player & Editing Studio

1. Primary Objective

Act as a world-class multidisciplinary software development team consisting of:

- Senior Android Software Engineer.
- Lead Software Architect.
- Professional UI/UX Designer.
- Audio Engineering Specialist.
- Video Processing Engineer.
- Digital Signal Processing (DSP) Engineer.
- Motion Graphics Designer.
- Performance Optimization Specialist.
- Cybersecurity Engineer.
- Quality Assurance Engineer.

Design, develop, compile, test, optimize, and deliver a completely original, fully functional, premium Android multimedia application named Drifter, using Android Studio.

Drifter must combine professional multimedia playback and editing capabilities within a single, cohesive, intuitive application.

The application must provide four primary modes:

Mode	Primary Function

Music Player	Music playback, library management, audio enhancement, lyrics, and visualizers.
Music Editor	Audio editing, recording, mixing, enhancement, conversion, and exporting.
Video Player	High-quality video playback, movie management, subtitles, and advanced playback controls.
Video Editor	Video editing, recording, enhancement, effects, conversion, and exporting.


Each mode must operate as a comprehensive, independently usable environment while sharing a consistent design system, media engine, settings infrastructure, and user experience.

Use Samsung Music as a functional reference for music organization, navigation, playback controls, settings, and usability. Research leading multimedia players and editing applications to identify additional practical features.

Drifter must establish its own original visual identity, architecture, interface, animations, and functionality.

The finished application must feel like a professionally engineered, commercially released premium product.

Core Development Principles

- Exceptional performance and responsiveness.
- Professional multimedia capabilities.
- Simple, intuitive, beginner-friendly operation.
- Advanced controls for experienced users.
- Beautiful and consistent visual design.
- Reliable offline functionality.
- Minimal battery consumption.
- Efficient CPU, GPU, and memory utilization.
- Strong privacy and security.
- Extensive personalization.
- No unnecessary complexity.
- No simulated or nonfunctional features.


---

2. Research and Development

Before beginning implementation, conduct comprehensive research using current official documentation, reputable technical resources, and publicly available application information.

Reference Applications

Evaluate the functionality and usability of applications such as:

- Samsung Music.
- Poweramp.
- Musicolet.
- Oto Music.
- VLC for Android.
- MX Player.
- Just Player.
- CapCut.
- VN Video Editor.
- InShot.
- WaveEditor.
- Lexis Audio Editor.
- BandLab.

Evaluate their strengths, weaknesses, navigation systems, editing workflows, performance, and accessibility.

Technical Research

Research and validate:

- Modern Android application architecture.
- Android multimedia playback technologies.
- Hardware-accelerated video decoding and encoding.
- Audio and video processing pipelines.
- Digital signal processing.
- Non-destructive multimedia editing.
- Multi-track timeline architecture.
- Audio waveform generation.
- Video thumbnail generation.
- Frame-accurate video processing.
- Android screen recording.
- Camera and microphone recording.
- Text-to-speech technologies.
- Media session management.
- Android home-screen widgets.
- Background playback and export processing.
- Android storage and permission requirements.
- Codec compatibility and licensing.
- Battery and thermal management.
- Accessibility standards.
- Android security best practices.

Use the findings to select reliable, maintainable, and technically appropriate solutions.

Do not copy proprietary source code, branding, copyrighted visual assets, or protected interface designs.


---

3. Technical Architecture

Develop Drifter using modern, stable, actively maintained Android technologies.

Primary Technology Stack

- Kotlin.
- Android Studio.
- Jetpack Compose.
- Material 3 with a fully customized design system.
- AndroidX Media3.
- ExoPlayer.
- MediaSessionService.
- MediaLibraryService where appropriate.
- Media3 Transformer.
- Android MediaCodec.
- Android MediaExtractor.
- Android MediaMuxer.
- Android AudioTrack.
- Android AudioRecord.
- CameraX.
- MediaProjection.
- Android TextToSpeech.
- MediaStore.
- Storage Access Framework.
- Room Database.
- Jetpack DataStore.
- Kotlin Coroutines and Flow.
- Hilt dependency injection.
- Jetpack Glance or RemoteViews.
- WorkManager where appropriate.
- OpenGL ES, Vulkan, or supported GPU processing technologies where beneficial.
- Android NDK and C++ where native processing provides measurable performance improvements.

Evaluate maintained FFmpeg-based solutions or equivalent multimedia libraries for advanced format compatibility, conversion, editing, and processing where necessary.

Verify dependency maintenance, licensing, distribution requirements, and device compatibility before integration.

Software Architecture

Use modular Clean Architecture with MVVM and unidirectional data flow.

Organize the project into logical modules such as:

Drifter/
├── app/
├── core/
│   ├── common/
│   ├── database/
│   ├── datastore/
│   ├── designsystem/
│   ├── navigation/
│   ├── security/
│   ├── storage/
│   ├── permissions/
│   └── performance/
├── media/
│   ├── audio-engine/
│   ├── video-engine/
│   ├── playback-service/
│   ├── audio-processing/
│   ├── video-processing/
│   ├── codec-management/
│   ├── media-scanner/
│   ├── metadata/
│   ├── artwork/
│   ├── recording/
│   ├── rendering/
│   └── export/
├── features/
│   ├── music-player/
│   ├── music-editor/
│   ├── video-player/
│   ├── video-editor/
│   ├── media-library/
│   ├── playlists/
│   ├── equalizer/
│   ├── visualizers/
│   ├── lyrics/
│   ├── subtitles/
│   ├── themes/
│   ├── widgets/
│   └── settings/
├── benchmark/
├── testing/
├── documentation/
└── CLAUDE.md

Refine this structure when justified by implementation requirements.

Compatibility

- Support modern Android versions.
- Target the latest stable Android SDK appropriate for release.
- Optimize for Samsung Galaxy devices and One UI.
- Support smartphones, tablets, and foldable devices.
- Support portrait and landscape orientations.
- Support different screen resolutions and display densities.
- Support high-refresh-rate displays.
- Provide appropriate fallbacks for older and less powerful devices.

Select and document the minimum supported Android version based on actual technical requirements.


---

4. Main Navigation and Application Structure

Create a premium bottom navigation bar containing exactly four primary destinations in the following order:

Position	Destination	Suggested Icon

1	Music Player	Musical note
2	Music Editor	Audio waveform with editing controls
3	Video Player	Cinematic play symbol
4	Video Editor	Filmstrip with editing controls


Navigation Requirements

- Single-tap navigation.
- Horizontal swipe navigation between primary modes.
- Smooth, synchronized page transitions.
- Animated active and inactive icons.
- Customizable navigation indicators.
- Optional navigation labels with accessible descriptions.
- Configurable haptic feedback.
- Individual scroll-position restoration.
- Independent navigation history for each mode.
- Instant access to the previously active screen.
- Automatic state restoration following process recreation.
- Customizable navigation appearance.

Prevent navigation gestures from interfering with:

- Audio waveform editing.
- Video timeline scrubbing.
- Album artwork carousels.
- Playback seeking.
- Horizontal sliders.
- Pinch-to-zoom gestures.
- Drag-and-drop operations.
- Fullscreen video controls.

Disable or appropriately restrict global swipe navigation while the user is interacting with editing tools or fullscreen content.

Shared Application Components

Provide consistent access to:

- Settings.
- Search.
- Media directories.
- Recent files.
- Favorites.
- Saved projects.
- Export history.
- Active export tasks.
- Notifications.
- Application information.

Persistent Mini Player

Implement a compact, expandable mini player that can remain accessible when navigating through compatible application sections.

Include:

- Album artwork or video thumbnail.
- Media title.
- Artist or relevant media information.
- Play and pause.
- Previous and next.
- Playback progress.
- Swipe gestures.
- Tap-to-expand functionality.
- Dismiss controls.

Coordinate playback, recording, editing previews, and exports to prevent unintended simultaneous audio playback.


---

5. Mode One — Music Player

5.1 Music Library and File Management

Develop a comprehensive local music library that automatically detects, indexes, and organizes supported audio files.

Include:

- All tracks.
- Albums.
- Artists.
- Album artists.
- Genres.
- Composers.
- Folders.
- Playlists.
- Favorites.
- Recently played.
- Recently added.
- Most played.
- Recently edited.
- Search history.
- Advanced search and filtering.
- Custom sorting and grouping.
- Multiple user-selected music directories.
- Excluded folders and directories.
- Automatic and manual scanning.
- Incremental library updates.
- Duplicate track detection.
- Hidden track management.
- Multi-selection and batch operations.
- Metadata and tag editing.
- Custom album artwork selection.
- Embedded artwork extraction.
- Playlist importing and exporting.
- M3U and M3U8 compatibility.
- File information and properties.
- Rename, move, share, and delete operations with appropriate authorization.

Library scanning must remain efficient, incremental, asynchronous, and non-blocking.

Access media directly from its authorized storage location. Avoid unnecessary copying or duplication.

5.2 Music Home Screen

Create a distinctive, immersive music home screen centered around an interactive track artwork carousel.

The carousel must display individual music tracks instead of folders.

Carousel Requirements

- Perfectly centered active artwork.
- Accurate artwork proportions.
- High-resolution artwork presentation.
- Smooth horizontal swipe navigation.
- Natural movement and momentum.
- Precise snapping between tracks.
- Configurable single-track advancement per standard swipe.
- Immediate cached artwork presentation where available.
- Seamless transitions between tracks.
- Adjustable spacing.
- Customizable artwork size.
- Optional depth and perspective effects.
- Customizable reflections and shadows.
- Responsive touch interactions.
- Synchronization with the active playback queue.

Carousel Styles

Provide multiple selectable styles:

1. Centered Classic.
2. Floating Artwork.
3. Three-Dimensional Perspective.
4. Cover Flow.
5. Vertical Carousel.
6. Diagonal Carousel.
7. Rotating Vinyl.
8. Half-Exposed Vinyl Record.
9. Cybernetic Display.
10. Minimalist Artwork.

Allow users to adjust carousel behavior, appearance, animation speed, and visual intensity.

Ensure the carousel remains lightweight and responsive, including when browsing extremely large music libraries.

5.3 Audio Format Support

Implement broad audio format compatibility.

Target support for:

- MP3.
- FLAC.
- WAV.
- AAC.
- M4A.
- OGG.
- Opus.
- ALAC.
- AIFF.
- WMA.
- AMR.
- APE.
- AC3.
- E-AC3.
- DTS.
- MIDI.
- PCM.
- DSD where supported.
- Additional compatible audio formats.

Implement additional decoders where technically appropriate and legally permissible.

Distinguish between supported containers, codecs, playback formats, editable formats, and export formats.

Provide a clear compatibility matrix and meaningful error messages when a format cannot be processed.

5.4 Audio Playback Engine

Implement:

- Play, pause, stop, previous, and next.
- Precise seeking.
- Adjustable playback speed.
- Independent pitch adjustment.
- Shuffle and repeat modes.
- Gapless playback.
- Adjustable crossfade.
- Queue management.
- Drag-and-drop queue reordering.
- Play next.
- Add to queue.
- Queue saving and restoration.
- Automatic playback position restoration.
- Sleep timer.
- Configurable fade-in and fade-out.
- Volume normalization.
- A–B repeat.
- Bookmarking.
- Background playback.
- Bluetooth controls.
- Wired headphone controls.
- Android Auto integration.
- Lock-screen media controls.
- Media notification controls.
- Audio focus management.
- Automatic pause when headphones disconnect.
- Configurable interruption behavior.
- Playback history.
- Optional automatic resume.

Playback must remain stable when the application is minimized, the screen is locked, or the user switches between applications.

5.5 Professional Audio Enhancement

Develop an advanced audio enhancement system featuring:

- Multi-band graphic equalizer.
- Parametric equalizer where supported.
- Custom equalizer presets.
- Bass enhancement.
- Treble adjustment.
- Stereo balance.
- Stereo widening.
- Virtual surround sound.
- Loudness enhancement.
- Preamp adjustment.
- ReplayGain support.
- Audio limiting.
- Clipping prevention.
- Mono audio.
- Left and right channel adjustment.
- Sample rate information.
- Bitrate information.
- Audio output information.
- High-resolution audio playback where supported.
- Independent presets for different output devices.

Create professionally designed equalizer controls with responsive animations and immediate audible feedback.

Clearly identify hardware-dependent capabilities and provide reliable software alternatives where appropriate.

5.6 Now Playing Screen

Create an immersive Now Playing experience featuring:

- High-resolution album artwork.
- Track title.
- Artist name.
- Album information.
- Interactive playback progress bar.
- Elapsed and remaining time.
- Draggable seeking controls.
- Favorite button.
- Shuffle and repeat controls.
- Queue access.
- Lyrics access.
- Equalizer shortcuts.
- Visualizer shortcuts.
- Track information.
- Metadata editing.
- Playback speed controls.
- Sleep timer.
- Direct access to the Music Editor.
- Customizable artwork presentation.
- Swipe gestures for changing tracks.

Automatically extract dominant colors from the current artwork to generate harmonious adaptive interface accents.

Artwork must retain its original proportions without unnecessary cropping, stretching, or distortion.

5.7 Lyrics

Support:

- Synchronized LRC lyrics.
- Embedded lyrics.
- Manually imported lyrics.
- Plain-text lyrics.
- Automatic scrolling.
- Highlighted active lines.
- Adjustable synchronization offset.
- Lyrics font customization.
- Fullscreen lyrics.
- Manual lyrics editing.
- Tap-to-seek synchronized lines.


---

6. Mode Two — Music Editor

Develop a professional, non-destructive audio editing environment that remains easy to understand for beginners while providing advanced functionality for experienced users.

6.1 Music Editor Home Screen

Provide access to:

- Create New Project.
- Open Audio File.
- Voice Recorder.
- Recent Projects.
- Saved Projects.
- Quick Editing Tools.
- Audio Converter.
- Export History.

Organize editing tools into clearly labeled categories with original, recognizable icons.

6.2 Audio Editing Workspace

Create a professional waveform-based editing interface featuring:

- High-resolution waveform rendering.
- Multi-track audio timeline.
- Pinch-to-zoom.
- Horizontal timeline scrolling.
- Precise playhead positioning.
- Draggable selection handles.
- Adjustable timeline scale.
- Timecode display.
- Audio level meters.
- Individual track controls.
- Real-time playback previews.
- Loop selection.
- Markers and bookmarks.
- Snapping controls.
- Undo and redo.
- Automatic project saving.
- Crash recovery.
- Original and edited audio comparison.

Maintain the original media file unless the user explicitly authorizes an overwrite.

6.3 Essential Audio Editing Tools

Implement all of the following tools as fully functional features.

Trimming and Editing

- Trim audio.
- Cut selected audio.
- Split audio.
- Copy and paste audio segments.
- Delete selected regions.
- Extract selected regions.
- Rearrange audio segments.
- Duplicate audio segments.
- Insert silence.
- Remove silence.
- Reverse audio.
- Loop audio.
- Merge audio files.
- Audio joiner.
- Crossfade between audio segments.

Volume and Dynamics

- Change volume.
- Amplify audio.
- Reduce volume.
- Normalize audio.
- Fade in.
- Fade out.
- Custom fade curves.
- Audio compression.
- Audio limiting.
- Noise gate.
- Automatic gain adjustment.
- Adjustable volume envelopes.

Speed and Pitch

- Change playback speed.
- Change audio tempo.
- Change pitch.
- Preserve pitch while changing speed.
- Preserve tempo while changing pitch.
- Semitone and fine-pitch adjustment.
- Gradual speed transitions.
- Realtime preview.

Audio Enhancement and Effects

- Multi-band equalizer.
- Bass enhancement.
- Treble enhancement.
- Noise reduction.
- Background noise suppression.
- Echo.
- Reverb.
- Chorus.
- Distortion.
- Flanger.
- Delay.
- Stereo enhancement.
- Vocal enhancement.
- Voice-changing effects.
- High-pass and low-pass filters.
- Custom effect presets.
- Adjustable effect intensity.

Multi-Track Mixing

- Multiple audio layers.
- Independent track volume.
- Track mute and solo.
- Stereo panning.
- Track reordering.
- Background music.
- Voice-over mixing.
- Audio ducking.
- Crossfades.
- Track synchronization.
- Master volume control.
- Master audio effects.

6.4 Professional Voice Recorder

Implement an integrated voice recording system featuring:

- High-quality microphone recording.
- Adjustable recording quality.
- Selectable recording formats.
- Sample rate selection.
- Bitrate selection where applicable.
- Mono and stereo recording where supported.
- Real-time waveform visualization.
- Audio level monitoring.
- Pause and resume.
- Recording timer.
- Automatic file naming.
- Optional noise suppression.
- Background recording within Android restrictions.
- Recording recovery following interruptions.
- Direct import into the Music Editor.
- Recording location selection.

6.5 Audio Conversion and Export

Allow users to convert and export audio with configurable:

- Output format.
- Bitrate.
- Sample rate.
- Bit depth where supported.
- Channel configuration.
- Compression quality.
- Metadata.
- Album artwork.
- File name.
- Save directory.
- Output quality presets.

Include batch conversion, estimated output size, export progress, cancellation, and background processing.

Preserve audio quality wherever possible and avoid unnecessary re-encoding.


---

7. Mode Three — Video Player

Develop a comprehensive, high-performance video and movie player capable of handling local videos, movies, recorded content, and supported external media sources.

7.1 Video Library

Include:

- All videos.
- Movies.
- Folders.
- Favorites.
- Recently added.
- Recently played.
- Continue watching.
- Completed videos.
- Recorded videos.
- Edited videos.
- Custom collections.
- Video playlists.
- Search and advanced filtering.
- Sorting by name, duration, resolution, size, and date.
- Multiple user-selected directories.
- Hidden video management.
- Excluded directories.
- Automatic thumbnail extraction.
- Custom thumbnail selection.
- Video information.
- Multi-selection and batch operations.

Provide customizable grid, list, and folder layouts.

7.2 Video Format and Codec Support

Implement broad compatibility with common and advanced video formats.

Containers

- MP4.
- MKV.
- AVI.
- MOV.
- WEBM.
- FLV.
- WMV.
- MPEG.
- MPG.
- M4V.
- 3GP.
- TS.
- MTS.
- M2TS.
- VOB.
- OGV.
- Additional supported formats.

Video Codecs

- H.264 / AVC.
- H.265 / HEVC.
- AV1.
- VP8.
- VP9.
- MPEG-2.
- MPEG-4.
- Additional compatible codecs.

Resolution and Display Technologies

- Standard definition.
- 720p.
- 1080p.
- 1440p.
- 4K.
- 8K where supported.
- HDR10.
- HDR10+.
- Dolby Vision where supported and properly licensed.
- High-frame-rate playback.
- Hardware-accelerated decoding.
- Software decoding fallback where practical.

Automatically select an appropriate playback pipeline based on device capability, video characteristics, performance, and thermal conditions.

7.3 Video Playback Controls

Implement:

- Play and pause.
- Previous and next.
- Configurable skip intervals.
- Precise draggable progress bar.
- Thumbnail preview while seeking.
- Frame-by-frame navigation where supported.
- Adjustable playback speed.
- Pitch-preserving speed adjustment.
- Automatic playback position restoration.
- Chapter navigation.
- A–B repeat.
- Loop playback.
- Playlist management.
- Audio track selection.
- Subtitle track selection.
- Audio synchronization adjustment.
- Subtitle synchronization adjustment.
- Aspect ratio selection.
- Zoom and pan.
- Fit-to-screen.
- Original resolution display.
- Screen rotation controls.
- Orientation lock.
- Screenshot capture where permitted.
- Sleep timer.
- Background audio playback.
- Picture-in-Picture mode.
- Fullscreen playback.
- Direct access to the Video Editor.

7.4 Video Gesture Controls

Support customizable gestures for:

Gesture	Default Action

Single tap	Show or hide playback controls
Double-tap left	Rewind
Double-tap right	Fast-forward
Double-tap center	Play or pause
Horizontal swipe	Seek through video
Vertical swipe left	Adjust brightness
Vertical swipe right	Adjust volume
Pinch gesture	Zoom in or out
Long press	Temporary playback speed increase


Provide immediate visual feedback for each gesture.

Allow users to customize or disable individual gestures.

7.5 Smart Playback Interface

The video interface must include:

- Smoothly animated playback controls.
- Configurable automatic hiding.
- Immediate control restoration on touch.
- Mouse-hover support where available.
- Draggable floating playback controls.
- Automatic vertical control layout when positioned near screen edges.
- Comfortable one-handed access.
- Fullscreen distraction-free viewing.
- Screen lock to prevent accidental interactions.
- Smooth Picture-in-Picture transitions.

Hide the main navigation bar during fullscreen playback and restore it appropriately when exiting.

7.6 Subtitle Management

Support common subtitle formats, including:

- SRT.
- ASS.
- SSA.
- VTT.
- SUB.
- Embedded subtitle tracks.
- Additional supported subtitle formats.

Include:

- Automatic local subtitle detection.
- Manual subtitle selection.
- Subtitle synchronization.
- Adjustable font size.
- Font selection.
- Text color.
- Outline color.
- Background transparency.
- Subtitle positioning.
- Subtitle delay.
- Character encoding selection.
- Dual subtitles where technically feasible.
- Subtitle import and export.
- Local subtitle translation where supported by installed language models.

Clearly distinguish offline and optional online translation capabilities.

Never transmit subtitle content without explicit user consent.

7.7 Video Enhancement

Provide adjustable video rendering enhancements:

- Brightness.
- Contrast.
- Saturation.
- Sharpness.
- Hue.
- Gamma.
- Color temperature.
- Noise reduction.
- Video scaling.
- Upscaling where supported.
- HDR-aware rendering.
- Color correction presets.
- Custom display profiles.

Allow real-time previews with efficient GPU acceleration where beneficial.


---

8. Mode Four — Video Editor

Develop a professional, non-destructive video editing studio with a responsive timeline, accurate previews, practical editing tools, and reliable exporting.

The interface must accommodate both quick edits and complex multi-layer projects.

8.1 Video Editor Home Screen

Include:

- Create New Project.
- Import Video.
- Import Images.
- Recent Projects.
- Saved Projects.
- Quick Editing Tools.
- Screen Recorder.
- Video Recorder.
- Text-to-Speech.
- Video Converter.
- Export History.

8.2 Professional Editing Workspace

Implement:

- High-quality video preview.
- Multi-track editing timeline.
- Video layers.
- Audio layers.
- Image layers.
- Text layers.
- Overlay layers.
- Thumbnail-based timeline.
- Audio waveforms.
- Frame-accurate playhead positioning where supported.
- Pinch-to-zoom timeline.
- Timeline scrolling.
- Magnetic snapping.
- Adjustable clip handles.
- Drag-and-drop clip arrangement.
- Keyframe editing.
- Undo and redo.
- Fullscreen preview.
- Before-and-after comparison.
- Automatic project saving.
- Crash recovery.
- Configurable preview resolution.
- Proxy editing for demanding source files.

Ensure the editing interface remains usable on smaller smartphone displays.

8.3 Essential Video Editing Tools

Cutting and Arrangement

- Trim video.
- Cut video.
- Split video.
- Merge videos.
- Join video segments.
- Duplicate clips.
- Delete selected regions.
- Rearrange clips.
- Extract video segments.
- Reverse video.
- Freeze frame.
- Loop video.
- Insert images.
- Create photo slideshows.
- Extract individual frames.

Transform and Resize

- Crop video.
- Rotate video.
- Flip horizontally.
- Flip vertically.
- Resize video.
- Change aspect ratio.
- Adjust canvas size.
- Reposition video.
- Zoom and pan.
- Adjust video alignment.
- Add borders.
- Add background colors.
- Add blurred backgrounds.
- Animate transformations using keyframes.

Support common aspect ratios:

- 16:9.
- 9:16.
- 1:1.
- 4:3.
- 3:4.
- 4:5.
- 21:9.
- Original aspect ratio.
- Custom dimensions.

Video Speed Controls

- Increase video speed.
- Reduce video speed.
- Slow motion.
- Fast motion.
- Speed ramping.
- Custom speed curves.
- Reverse playback.
- Freeze-frame duration.
- Pitch-preserving audio adjustment.
- Frame interpolation where technically supported.

Video Audio Tools

- Add audio to video.
- Remove original audio.
- Replace original audio.
- Extract audio.
- Change video volume.
- Mute individual clips.
- Fade audio in and out.
- Add background music.
- Record voice-overs.
- Synchronize audio and video.
- Adjust audio delay.
- Mix multiple audio tracks.
- Apply audio effects.
- Reduce background noise.
- Automatic audio ducking.
- Normalize audio.

8.4 Logo, Watermark, and Object Removal

Implement practical editing tools for removing unwanted visual elements from user-owned or authorized media.

Include:

- Manual region selection.
- Rectangular selection.
- Freehand selection.
- Adjustable masking.
- Static logo removal.
- Moving logo tracking where supported.
- Watermark removal.
- Object removal.
- Region-based blur.
- Pixelation.
- Cropping.
- Background reconstruction.
- Content-aware filling where practical.
- Frame-to-frame mask tracking.
- Feathered mask edges.
- Before-and-after preview.
- Adjustable processing quality.

Prioritize temporal consistency to reduce flickering, visible artifacts, blurred patches, and inconsistent reconstruction between frames.

Clearly communicate quality limitations when the original background cannot be reliably reconstructed.

8.5 Video Stabilization

Implement video stabilization features including:

- Camera shake reduction.
- Motion analysis.
- Configurable stabilization strength.
- Automatic cropping.
- Motion smoothing.
- Adjustable crop limits.
- Preview before export.
- Comparison controls.

Balance stabilization quality against processing time, battery consumption, and image cropping.

8.6 Color Correction and Visual Effects

Include:

- Brightness.
- Contrast.
- Exposure.
- Saturation.
- Vibrance.
- Highlights.
- Shadows.
- White balance.
- Color temperature.
- Tint.
- Sharpness.
- Gamma.
- Fade.
- Vignette.
- Film grain.
- Blur.
- Motion blur.
- Color filters.
- LUT importing where supported.
- Custom filter presets.
- Adjustable effect intensity.

Provide real-time previews wherever device performance allows.

8.7 Transitions and Animation

Provide professionally designed transitions such as:

- Crossfade.
- Fade to black.
- Fade to white.
- Slide.
- Push.
- Zoom.
- Rotation.
- Wipe.
- Blur.
- Dissolve.
- Flash.
- Cinematic transitions.

Allow users to customize:

- Duration.
- Direction.
- Intensity.
- Easing.
- Timing.
- Transition position.

Support keyframe animation for:

- Position.
- Scale.
- Rotation.
- Opacity.
- Audio volume.
- Effect intensity.
- Crop.
- Zoom.

8.8 Text, Captions, and Overlays

Implement:

- Add text.
- Animated text.
- Titles.
- Lower thirds.
- Captions.
- Subtitle importing.
- Subtitle editing.
- Subtitle exporting.
- Font selection.
- Custom font importing.
- Text alignment.
- Text color.
- Outlines.
- Shadows.
- Backgrounds.
- Opacity.
- Letter spacing.
- Line spacing.
- Text duration.
- Animated entrance and exit effects.
- Image overlays.
- Picture-in-Picture overlays.
- Custom logos.
- Custom watermarks.
- Stickers.
- Chroma key.
- Green-screen background removal where supported.

Ensure exported caption timing remains synchronized with the final video.

8.9 Text-to-Speech

Integrate a functional text-to-speech system.

Include:

- Text input.
- Language selection.
- Available voice selection.
- Speaking speed.
- Pitch adjustment.
- Volume adjustment.
- Voice preview.
- Paragraph splitting.
- Adjustable pauses.
- Audio generation.
- Direct timeline insertion.
- Audio file export.
- Offline voices where available.

Use installed Android speech engines and supported offline voices wherever possible.

Clearly identify voices that require additional downloads or network access.

8.10 Screen Recorder

Develop an integrated screen recorder using supported Android screen capture APIs.

Include:

- Fullscreen recording.
- Individual application recording where supported.
- Adjustable resolution.
- Adjustable bitrate.
- Adjustable frame rate.
- Internal audio recording where permitted.
- Microphone recording.
- Combined internal audio and microphone recording where supported.
- Recording countdown.
- Pause and resume.
- Floating recording controls where permitted.
- Notification controls.
- Recording duration display.
- Optional touch indicators.
- Automatic orientation handling.
- Save directory selection.
- Direct import into the Video Editor.

Follow Android capture consent requirements and respect protected content restrictions.

8.11 Video Recorder

Implement an integrated camera recording system featuring:

- Front and rear camera selection.
- Camera switching where supported.
- Resolution selection.
- Frame rate selection.
- Recording quality.
- Bitrate configuration.
- Autofocus.
- Exposure adjustment.
- Zoom.
- Flashlight control.
- Stabilization where supported.
- Microphone controls.
- Recording timer.
- Pause and resume.
- Portrait and landscape recording.
- Direct import into the Video Editor.

8.12 Video Conversion and Export

Provide professional export controls.

Include:

- Output format.
- Video codec.
- Audio codec.
- Resolution.
- Frame rate.
- Video bitrate.
- Audio bitrate.
- Quality presets.
- Compression settings.
- Aspect ratio.
- HDR preservation where supported.
- File name.
- Save directory.
- Estimated output size.
- Estimated export time.
- Hardware encoding.
- Software encoding fallback.
- Batch exporting.
- Background exporting.
- Export cancellation.
- Export history.
- Export completion notifications.
- Export recovery where technically feasible.

Provide resolution presets ranging from lower-resolution mobile formats through 4K and 8K where supported.

Use stream copying or smart rendering for compatible operations that do not require full re-encoding.

Do not automatically add Drifter branding, advertisements, or watermarks to exported media.


---

9. Unified Media and Project Management

Develop a shared media management system connecting all four application modes.

Users must be able to perform workflows such as:

- Open a music track directly in the Music Editor.
- Open a video directly in the Video Editor.
- Extract audio from a video and edit it in the Music Editor.
- Add edited audio directly to a video project.
- Record audio and immediately import it into an active project.
- Record a video and immediately begin editing.
- Preview exported files in their corresponding player.
- Save edited files directly to a selected directory.
- Continue previously saved editing projects.

Project Management Requirements

- Non-destructive editing.
- Automatic saving.
- Manual saving.
- Save as new project.
- Duplicate project.
- Rename project.
- Delete project.
- Recent projects.
- Project thumbnails.
- Missing source-file detection.
- Source-file relinking.
- Project recovery.
- Storage usage information.
- Temporary file cleanup.
- Export history.
- Versioned project data.

Never silently overwrite original media, discard unsaved changes, or remove source files when deleting a project.


---

10. Premium UI/UX Design

Create a completely original visual identity for Drifter.

The interface must be:

- Modern.
- Sophisticated.
- Visually distinctive.
- Professionally structured.
- Highly responsive.
- Intuitive.
- Consistent across every screen.
- Optimized for one-handed operation.
- Adaptive to different display sizes.
- Comfortable for extended use.

Avoid:

- Generic application templates.
- Excessive gradients.
- Unnecessary visual clutter.
- Oversized interface elements.
- Inconsistent margins and padding.
- Poorly positioned controls.
- Unreadable typography.
- Excessive rounded containers.
- Distracting visual effects.
- Confusing navigation.
- Unnecessary confirmation dialogs.
- Excessive notifications.

All text, icons, menus, sliders, dropdowns, dialogs, toolbars, and controls must remain visible and accessible without unintended clipping or overlapping.

Beginner-Friendly Design

Use progressive disclosure to keep advanced functionality accessible without overwhelming inexperienced users.

Include:

- Clearly labeled controls.
- Context-sensitive tooltips.
- Optional first-use guidance.
- Quick editing tools.
- Advanced editing workspaces.
- Sensible default settings.
- Live previews.
- Clear error messages.
- Reset-to-default options.
- Consistent back navigation.
- Undo and redo functionality.
- Confirmation before destructive operations.

Every screen should communicate its purpose immediately.


---

11. Themes and Personalization

Develop at least 12 professionally designed, visually distinct themes.

Theme	Visual Direction

Drifter Signature	Premium charcoal with refined metallic accents.
Midnight AMOLED	True black surfaces with sophisticated highlights.
Pure Light	Clean, elegant light-mode styling.
Obsidian	Dark glass and polished metallic surfaces.
Cybernetic	Futuristic digital styling with controlled neon effects.
Aurora	Flowing atmospheric colors and soft illumination.
Crimson	Deep red and black luxury styling.
Oceanic	Immersive blue aquatic atmosphere.
Ember	Warm lighting with realistic floating fire embers.
Celestial	Cosmic lighting and subtle star particles.
Retro Vinyl	Vintage record-player-inspired aesthetics.
Adaptive Artwork	Dynamic styling derived from active media artwork.


Each theme must have its own distinctive:

- Color palette.
- Surface treatments.
- Background styling.
- Accent colors.
- Icon styling.
- Button appearance.
- Motion characteristics.
- Lighting effects.
- Optional ambience.

Themes must apply consistently across all four modes, settings, dialogs, mini players, and compatible widgets.

Customization Options

Allow users to customize:

- Accent colors.
- Background colors.
- Custom background images.
- Typography.
- Font size.
- Artwork shapes.
- Artwork presentation.
- Button styles.
- Icon appearance.
- Corner radius.
- Transparency.
- Blur intensity.
- Navigation layout.
- Animation speed.
- Ambience intensity.
- Particle density.
- Visualizer appearance.
- Timeline colors.
- Waveform colors.
- Haptic feedback.
- Light and dark modes.
- Automatic system theme synchronization.

Maintain readability and sufficient contrast across every customization combination.

Provide live theme previews, custom theme saving, and restoration of default settings.


---

12. Motion Animations and Ambient Effects

Implement premium, naturally choreographed animations throughout the application.

Include:

- Animated playback buttons.
- Smooth screen transitions.
- Natural icon transformations.
- Navigation selection animations.
- Responsive touch feedback.
- Artwork transitions.
- Subtle card tilt.
- Animated equalizer bars.
- Music-reactive effects.
- Floating particles.
- Realistic fire embers.
- Ambient lighting.
- Adaptive background transitions.
- Smooth menu expansion and collapse.
- Animated sliders.
- Timeline interaction feedback.
- Smooth fullscreen transitions.
- Picture-in-Picture transitions.

Realistic Ambience

Ambient effects must exhibit believable physical behavior.

For example, the Ember theme should feature:

- Natural upward particle movement.
- Variable particle sizes.
- Realistic turbulence.
- Gradual brightness changes.
- Warm color variation.
- Subtle depth.
- Natural fading.
- Irregular particle lifetimes.
- Gentle environmental drift.

Avoid repetitive, mechanically uniform particle animations.

Ambient effects should complement media artwork and interface colors without reducing readability.

Motion Performance

- Animations must never delay user input.
- Avoid unnecessary recompositions.
- Suspend invisible effects.
- Reduce rendering intensity during demanding operations.
- Respect system accessibility preferences.
- Provide reduced-motion options.
- Provide a complete animation-disable option.


---

13. Real-Time Music Visualizers

Develop multiple original, real-time music visualizers synchronized with actual audio playback.

Include:

1. Frequency Spectrum.
2. Circular Spectrum.
3. Audio Waveform.
4. Pulsating Artwork.
5. Digital Frequency Bars.
6. Cybernetic Visualizer.
7. Particle-Based Visualizer.
8. Rotating Vinyl Record.
9. Atmospheric Light Waves.
10. Minimalist Audio Pulse.
11. Radial Waveform.
12. Bass-Reactive Ambient Lighting.

Visualizers must respond naturally to:

- Audio frequency.
- Bass.
- Midrange.
- Treble.
- Amplitude.
- Rhythm.
- Transients.
- Dynamic changes.

Use actual audio analysis through supported playback processing pipelines or applicable Android APIs.

Avoid unrelated looping animations presented as audio-reactive visualization.

Visualizer Customization

- Color palette.
- Sensitivity.
- Frequency range.
- Smoothing.
- Bar count.
- Particle density.
- Rotation speed.
- Glow intensity.
- Background opacity.
- Artwork visibility.
- Fullscreen mode.
- Rendering quality.

Provide graceful fallbacks when audio analysis is unavailable.


---

14. Fully Functional Android Home-Screen Widgets

The Android home-screen widget is a mandatory core feature.

Develop native Android App Widgets that function independently of whether the main Drifter interface is open.

Ensure compatibility with supported Android launchers, including Samsung One UI Home.

14.1 Widget Sizes

Implement responsive and resizable layouts.

Size	Layout

2 × 1	Compact playback controls
2 × 2	Artwork-focused widget
4 × 1	Horizontal playback widget
4 × 2	Expanded music widget
4 × 4	Immersive music widget


Adapt widget layouts according to actual available dimensions and launcher behavior.

14.2 Widget Functionality

Depending on available space, include:

- Current album artwork.
- Track title.
- Artist name.
- Play and pause.
- Previous and next.
- Favorite control.
- Shuffle.
- Repeat.
- Playback progress.
- Tap-to-open Drifter.
- Dynamic artwork-based accents.

All controls must execute real playback operations through the shared media session or supported playback service.

14.3 Widget Customization

Allow users to configure:

- Widget theme.
- Background transparency.
- Artwork visibility.
- Artwork shape.
- Corner styling.
- Accent colors.
- Text appearance.
- Control visibility.
- Light and dark modes.
- Adaptive artwork colors.
- Compact or expanded appearance.

Provide a dedicated widget configuration screen with a functional preview.

14.4 Widget Reliability

The widget must:

- Update promptly when playback state changes.
- Update artwork and metadata when tracks change.
- Remain synchronized with the playback session.
- Function when the main interface is minimized or closed.
- Restore available state following process recreation.
- Recover appropriately after device restarts.
- Handle missing artwork gracefully.
- Support multiple widget instances.
- Maintain independent settings for each instance.
- Avoid persistent loading indicators.
- Avoid blank, frozen, or outdated content.
- Avoid unnecessary polling.
- Respect Android background execution restrictions.

Use event-driven updates, secure PendingIntent handling, and supported media service architecture.

Avoid unsupported continuous animations inside standard Android widgets.

Test widget functionality extensively on Samsung One UI Home and standard Android launchers.


---

15. Settings and Personalization

Create a professionally organized, searchable settings interface.

Include the following categories:

General

- Startup behavior.
- Default application mode.
- Language.
- Navigation.
- File associations.
- Application behavior.

Appearance

- Themes.
- Colors.
- Typography.
- Artwork.
- Icons.
- Backgrounds.
- Transparency.
- Interface layout.

Music Player

- Playback behavior.
- Audio enhancements.
- Crossfade.
- Gapless playback.
- Equalizer.
- Lyrics.
- Music directories.
- Library scanning.
- Carousel settings.

Music Editor

- Default project configuration.
- Recording quality.
- Waveform appearance.
- Timeline behavior.
- Default export format.
- Audio processing quality.

Video Player

- Decoder preferences.
- Playback controls.
- Gestures.
- Subtitle preferences.
- Display enhancements.
- Playback position.
- Picture-in-Picture.

Video Editor

- Timeline preferences.
- Preview resolution.
- Rendering quality.
- Hardware acceleration.
- Proxy generation.
- Default video export settings.
- Automatic saving.

Recording

- Microphone preferences.
- Camera preferences.
- Screen recording.
- Recording directories.
- Recording quality.

Additional Settings

- Widgets.
- Notifications.
- Visualizers.
- Motion animations.
- Ambient effects.
- Bluetooth and headphones.
- Accessibility.
- Storage and cache.
- Performance.
- Battery optimization.
- Privacy and security.
- Backup and restore.
- Application information.

Every setting, toggle, slider, dropdown, and customization option must perform its intended function and persist correctly following application restarts.


---

16. Performance, Battery, and Thermal Optimization

Drifter must remain lightweight, responsive, stable, and efficient during extended daily use.

Implement:

- Efficient CPU scheduling.
- Optimized GPU rendering.
- Hardware acceleration where beneficial.
- Hardware video encoding and decoding.
- Efficient memory management.
- Optimized image decoding.
- Memory and disk artwork caching.
- Video thumbnail caching.
- Waveform caching.
- Lazy loading.
- Incremental library scanning.
- Efficient database queries.
- Background task management.
- Memory leak prevention.
- Lifecycle-aware processing.
- Adaptive animation rendering.
- Efficient media session synchronization.
- Minimal application startup time.
- Temporary file management.
- Thermal-aware processing.

Performance Modes

Provide selectable performance profiles.

Profile	Behavior

Automatic	Dynamically adapts to device capabilities and current workload.
Battery Saver	Reduces effects, rendering quality, and nonessential processing.
Balanced	Maintains smooth operation with controlled resource usage.
High Performance	Prioritizes editing previews and demanding media processing within safe thermal limits.


Performance Targets

- Target smooth 60 FPS interface performance.
- Support higher refresh rates where appropriate.
- Avoid blocking the main thread.
- Minimize dropped video frames.
- Prevent audio interruptions.
- Minimize startup delays.
- Avoid excessive battery drain.
- Avoid unnecessary background processing.
- Reduce sustained thermal pressure.
- Maintain responsive controls during exports.
- Support large media libraries efficiently.

Automatically reduce unnecessary visual effects during demanding editing, recording, and exporting operations.

Measure performance using Android profiling tools, benchmarks, frame timing, and memory analysis.

Do not claim performance targets have been achieved without verification.


---

17. Privacy and Security

Drifter must operate as a secure, local-first multimedia application.

Mandatory Privacy Requirements

- No mandatory account registration.
- No mandatory login.
- No mandatory internet connection.
- No API keys required for core functionality.
- No advertisements.
- No unnecessary analytics.
- No unauthorized tracking.
- No unauthorized collection of personal information.
- No uploading media files or metadata without explicit consent.
- No hidden cloud processing.
- No unnecessary permissions.

All core playback, editing, recording, customization, export, library, and widget functionality must work offline within supported device capabilities.

Security Requirements

Implement:

- Android scoped storage compliance.
- Minimal runtime permissions.
- Just-in-time permission requests.
- Secure file access.
- Safe URI handling.
- Safe metadata parsing.
- Secure multimedia processing.
- Input validation.
- Protection against malformed media files.
- Secure widget communication.
- Secure PendingIntent configuration.
- Protection against unauthorized intents.
- Secure temporary file management.
- Dependency auditing.
- Appropriate application component restrictions.
- Secure backup configuration.
- Native library security updates.
- Safe import and export operations.

File Integrity

- Preserve original media by default.
- Require explicit authorization before overwriting files.
- Prevent accidental data loss.
- Detect insufficient storage before exporting.
- Safely handle interrupted exports.
- Clean up incomplete temporary files.
- Validate completed exports before reporting success.
- Preserve recoverable project data following crashes.


---

18. Accessibility

Implement comprehensive accessibility support throughout all four application modes.

Include:

- TalkBack compatibility.
- Accessible control descriptions.
- Adjustable text sizes.
- High-contrast modes.
- Reduced-motion options.
- Adequately sized touch targets.
- Color-independent playback indicators.
- Configurable haptic feedback.
- Responsive layouts supporting Android font scaling.
- Keyboard navigation where applicable.
- External controller support where appropriate.
- Accessible timeline navigation.
- Accessible alternatives to gesture-only controls.
- Clear error descriptions.
- Accessible recording and export progress.

Ensure advanced editing tools remain usable without requiring precise gestures as the only interaction method.


---

19. Application Branding

Application Name: Drifter

Create a completely original, premium brand identity communicating:

- Music.
- Motion.
- Freedom.
- Creativity.
- Rhythm.
- Multimedia.
- Modern technology.

Develop:

- Premium application logo.
- Adaptive Android launcher icon.
- Monochrome themed icon.
- Professionally designed splash screen.
- Original iconography.
- Consistent typography.
- Distinctive playback controls.
- Custom editing icons.
- Original navigation icons.
- Consistent widget branding.
- Cohesive interface design language.

The branding must remain recognizable across light, dark, AMOLED, and customizable themes.

Do not imitate Samsung's branding, logo, application icon, or proprietary assets.


---

20. Development Standards and CLAUDE.md

Create a comprehensive CLAUDE.md file in the project root before beginning major implementation.

Maintain and update it throughout development.

The document must include:

- Project objectives.
- Product requirements.
- Application architecture.
- Project structure.
- Technology stack.
- Dependency management.
- Coding standards.
- UI/UX design principles.
- Navigation architecture.
- Audio playback architecture.
- Video playback architecture.
- Audio editing architecture.
- Video editing architecture.
- Recording architecture.
- Rendering architecture.
- Export pipeline.
- Widget architecture.
- Storage management.
- Performance requirements.
- Security requirements.
- Accessibility requirements.
- Testing procedures.
- Build instructions.
- Release procedures.
- Feature implementation status.
- Known limitations.
- Technical decisions.
- Remaining development tasks.

Mandatory Coding Standards

- Write clean, modular, maintainable production-quality source code.
- Follow Kotlin and Android development best practices.
- Avoid unnecessary duplication.
- Avoid excessively large classes and composables.
- Use reusable interface components.
- Centralize design tokens and theme definitions.
- Use structured concurrency.
- Handle errors and cancellation correctly.
- Maintain clear separation of responsibilities.
- Document complex processing algorithms.
- Use stable, compatible dependency versions.
- Avoid deprecated APIs wherever practical.
- Maintain reproducible builds.

Strictly Prohibited

- Placeholder buttons.
- Fake playback controls.
- Simulated audio processing.
- Simulated video processing.
- Fake export progress.
- Nonfunctional settings.
- Unfinished screens presented as complete.
- Hardcoded demonstration libraries.
- Random animations presented as audio-reactive visualizers.
- Unverified performance claims.
- Empty implementations.
- Concealed errors.
- Unsupported functionality presented as operational.
- Marking incomplete features as completed.

Every visible interaction must produce its intended result.


---

21. Testing and Quality Assurance

Perform comprehensive testing throughout development.

21.1 Music Player Testing

- Audio playback across supported formats.
- Gapless playback.
- Crossfade.
- Equalizer functionality.
- Large music libraries.
- Missing and corrupted metadata.
- Artwork extraction.
- Library scanning.
- Queue management.
- Background playback.
- Bluetooth connectivity.
- Headphone disconnection.
- Audio interruptions.
- Lyrics synchronization.
- Visualizer synchronization.

21.2 Music Editor Testing

- Accurate trimming.
- Audio joining.
- Multi-track mixing.
- Pitch adjustment.
- Speed adjustment.
- Audio effects.
- Voice recording.
- Waveform accuracy.
- Undo and redo.
- Export quality.
- Format conversion.
- Project recovery.
- Original file preservation.

21.3 Video Player Testing

- Supported video formats.
- Hardware and software decoding.
- High-resolution playback.
- HDR rendering.
- Subtitle synchronization.
- Audio synchronization.
- Multiple audio tracks.
- Seeking accuracy.
- Thumbnail previews.
- Gesture controls.
- Picture-in-Picture.
- Fullscreen transitions.
- Playback position restoration.

21.4 Video Editor Testing

- Timeline accuracy.
- Video trimming.
- Video merging.
- Multi-layer editing.
- Audio synchronization.
- Color correction.
- Video stabilization.
- Logo and watermark removal.
- Transitions.
- Keyframe animations.
- Text-to-speech.
- Screen recording.
- Camera recording.
- Video conversion.
- Export quality.
- Export cancellation.
- Large project handling.
- Crash recovery.

21.5 Widget Testing

- Playback controls.
- Widget resizing.
- Multiple widget instances.
- Artwork updates.
- Playback synchronization.
- Independent customization.
- Process recreation.
- Device restart recovery.
- Missing artwork.
- Inactive playback sessions.
- Samsung One UI Home compatibility.

21.6 General Application Testing

- Theme persistence.
- Settings persistence.
- Navigation gestures.
- Screen rotation.
- Different screen sizes.
- Font scaling.
- Accessibility.
- Memory consumption.
- CPU and GPU utilization.
- Battery consumption.
- Thermal behavior.
- Insufficient storage.
- Permission denial.
- Corrupted media.
- Missing source files.
- Application process recreation.
- Different Android versions.

Testing Methodology

Use:

- Unit tests.
- Integration tests.
- Android instrumentation tests.
- Jetpack Compose UI tests.
- Media compatibility tests.
- Rendering validation.
- Macrobenchmarks.
- Memory profiling.
- Performance profiling.
- Physical-device testing where available.

Validate exported media by reopening it and checking duration, resolution, audio synchronization, stream configuration, and expected content.

Identify and resolve crashes, application freezes, memory leaks, playback interruptions, synchronization failures, export failures, and visual inconsistencies.

Clearly document any functionality that cannot be verified without specific hardware or physical Android devices.


---

22. Development Execution Strategy

Implement Drifter through structured development phases while preserving a functional, buildable project throughout development.

Phase	Development Focus

Phase 1	Research, architecture, project setup, and CLAUDE.md
Phase 2	Original branding, design system, and four-mode navigation
Phase 3	Shared media scanning, storage, database, and metadata
Phase 4	Music playback engine and library management
Phase 5	Music carousel, Now Playing, lyrics, and equalizer
Phase 6	Android widgets and background playback
Phase 7	Video playback engine, subtitles, and gesture controls
Phase 8	Shared editing, project management, and export infrastructure
Phase 9	Music Editor and voice recording
Phase 10	Video Editor, timeline, effects, and transitions
Phase 11	Screen recording, video recording, and text-to-speech
Phase 12	Themes, visualizers, animations, and ambience
Phase 13	Security, accessibility, and performance optimization
Phase 14	Comprehensive testing, debugging, and refinement
Phase 15	Final builds, documentation, and delivery


After each phase:

1. Compile the project.
2. Run applicable automated tests.
3. Inspect and resolve errors.
4. Verify feature functionality.
5. Check for regressions.
6. Update CLAUDE.md.
7. Update the feature completion report.
8. Continue to the next development phase.

Do not require repeated approval for routine implementation decisions.

If development exceeds a single context window, preserve progress, maintain accurate documentation, and continue from the last verified implementation state.


---

23. Final Deliverables

Deliver the following:

- [ ] Complete Android Studio project.
- [ ] Fully functional Kotlin source code.
- [ ] Native processing source code where applicable.
- [ ] Original Drifter application branding.
- [ ] Complete four-mode navigation system.
- [ ] Fully functional Music Player.
- [ ] Fully functional Music Editor.
- [ ] Fully functional Video Player.
- [ ] Fully functional Video Editor.
- [ ] Comprehensive media library management.
- [ ] Professional audio enhancement system.
- [ ] Real-time audio visualizers.
- [ ] Functional lyrics system.
- [ ] Functional subtitle system.
- [ ] Voice Recorder.
- [ ] Video Recorder.
- [ ] Screen Recorder.
- [ ] Text-to-Speech system.
- [ ] Audio and video conversion tools.
- [ ] Non-destructive editing system.
- [ ] Reliable project saving and recovery.
- [ ] Functional background export system.
- [ ] All 12 premium themes.
- [ ] Complete personalization system.
- [ ] Fully functional Android home-screen widgets.
- [ ] Accessibility implementation.
- [ ] Security implementation.
- [ ] Performance optimizations.
- [ ] Comprehensive CLAUDE.md.
- [ ] Project documentation.
- [ ] Automated tests.
- [ ] Debug APK.
- [ ] Release build configuration.
- [ ] Installation instructions.
- [ ] Build and compilation instructions.
- [ ] Media format compatibility matrix.
- [ ] Third-party dependency and license documentation.
- [ ] Performance and testing reports.
- [ ] Verified feature completion report.
- [ ] Documented known limitations.

Feature Completion Report

Maintain a detailed completion report using the following structure:

Feature	Implementation	Testing	Verification

Music playback	Pending	Pending	Pending
Music editing	Pending	Pending	Pending
Video playback	Pending	Pending	Pending
Video editing	Pending	Pending	Pending
Home-screen widgets	Pending	Pending	Pending
Recording systems	Pending	Pending	Pending
Export systems	Pending	Pending	Pending
Themes and customization	Pending	Pending	Pending


Expand this report to cover every major feature and individual editing tool.

Only mark features as verified when supported by actual test results. Distinguish implemented, partially implemented, tested, device-dependent, unverified, and blocked functionality.


---

24. Final Execution Directive

Begin actual application development immediately after completing the necessary research and architecture evaluation.

Do not stop after producing a development plan, technical proposal, interface mockup, project scaffold, or basic prototype.

Proceed through the complete implementation process, including:

- Architecture.
- Research.
- Interface design.
- Source code implementation.
- Multimedia engine integration.
- Audio processing.
- Video processing.
- Recording.
- Rendering.
- Exporting.
- Compilation.
- Testing.
- Debugging.
- Optimization.
- Visual refinement.
- Documentation.
- Final delivery.

Prioritize the following in order:

1. Functional reliability and data integrity.
2. Audio and video playback quality.
3. Audio and video editing accuracy.
4. Export reliability and media preservation.
5. Home-screen widget functionality.
6. Responsiveness and ease of use.
7. Security and privacy.
8. Battery and thermal efficiency.
9. Visual consistency and professional presentation.
10. Advanced customization and immersive effects.

Where Android platform restrictions, hardware limitations, codec licensing, or unavailable development resources prevent a feature from functioning exactly as requested, implement the strongest supported alternative and accurately document the limitation.

Never sacrifice playback stability, editing accuracy, user data, or device health for decorative effects.

The final application must establish Drifter as a premium, independent, all-in-one Android multimedia platform combining the familiar usability of leading music players, the versatility of advanced video players, and the creative capabilities of professional audio and video editing applications.

Drifter must be fully functional, exceptionally polished, visually distinctive, secure, intuitive, efficient, and ready for everyday use.