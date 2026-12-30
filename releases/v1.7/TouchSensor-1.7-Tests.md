# TouchSensor 1.7 · Проверка сборки с Python

Тесты выполнены на Linux без запуска Android-эмулятора. В полном прогоне JVM получено 148 строк PASS. Одна строка может включать несколько сценариев.

## Сборка

| Проверка | Результат |
|---|---|
| Приложение | com.nodeframe.mobile · версия 1.7 · код 170 · Android 7.0+ · target SDK 35 |
| Gradle из архива | assembleDebug, lintDebug, assembleDebugAndroidTest прошли. На устройство тестовый APK не устанавливали |
| Android Lint | 0 ошибок, 39 предупреждений |
| Обновление | APK Signature Scheme v2, тот же сертификат отладки, что у проверенной сборки 1.67 |
| Нативный код | Сборка из архива с NDK r27c. Все 4 варианта libtspython.so совпали побайтно. В APK проверено выравнивание 16 КиБ |
| Разрешения | Новых разрешений Android нет. ScriptService имеет собственный процесс, isolatedProcess=true и exported=false |
| Исходники | Сверены 483 файла архива с рабочей папкой и распакованным проектом. Включены локальная сборка MicroPython, лицензии и 24 файла примеров |
| Справочник | В обоих языках по 163 ноды и 986 статических параметров. Офлайн HTML проверен в jsdom, включая поиск и выгрузку вложенных файлов |

Из 134 внутренних файлов APK чистая и инкрементальная сборки различались в classes3.dex. После декодирования совпали таблицы классов и 325 072 строки инструкций. Для скачивания выбран APK чистой сборки.

## Python

- Host JNI использует тот же исходный код интерпретатора и те же скрипты, что встроены в APK. Проверены явное подтверждение кода, UTF-8, ошибки, лимит времени и восстановление после сбоя.
- Девять макросов и три сигнальных шаблона прошли проверку. Включены разрезы с двумя эффектами на каждом бите и откат ошибочной команды.
- Для трёх шаблонов совпали 360 из 360 отсчётов Live и Bake. В проекте с анимированным титром совпали все пиксели на восьми проверенных кадрах при отрисовке средствами Java2D.
- В дополнительной проверке вызвали JNI 4152 раза, включая 36 разных коротких скриптов и цепочку из двух Python-нод. В предпросмотре 540 × 540 скрипт видел проект 2160 × 2160. В Bake каждая нода вычислена 1800 раз. Все 1800 обратных отсчётов после повторного открытия совпали с ожидаемыми, повторных вызовов Python не было.

## Что проверить на телефоне

Открой «Проекты → Примеры → Python · Phase» и «Python · Pulse». Проверь ввод с клавиатуры, обмен с изолированным процессом Android, выбор и сохранение .py, жесты в Cut Edit, фоновые уведомления и аппаратное кодирование. Скорость и стабильность на реальном устройстве не измерялись.

## Контрольные суммы SHA-256

~~~text
51e1e3adec7730f447a2ee327be903833ef4ee22942bf5d6613dd7e09f87d1cc  TouchSensor-1.7-Guide.html
b3d9b8b8df108856f253154bb2b4babeaaf690cff44739a832eec1c01e0d1f83  TouchSensor-1.7-Phone-checks.md
9da17100d80141fb69d1c1f5ded9ef0f86888ce3cbb3739689f8577821dc8845  TouchSensor-1.7-Python.zip
b6ab712b3b9513a1c54857f98a063dc8883fe6a013d92fa9948bf02e15e752d8  TouchSensor-1.7-SKILL.md
0eb0a8760ceee413424d7380f5bc3190e1292bbf260d186b3e9b4564b8796c8f  TouchSensor-1.7-SKILL.ru.md
8b2fe1d235d2c33ecfa7a3507b775837f0e73867238c7803eb52133d9d0106be  TouchSensor-1.7-source.zip
4fb240eae4a5922171f4e9cad889f2361ffb2b0e700b6afd9edf7eae85e425c5  TouchSensor-1.7.apk
~~~

## Результаты программы проверки

~~~text
PASS Export folder: restore, names, recording, rollback, revocation and access ownership
PASS Pre-echo · no early frames on 15 attacks in Pulse and Accents
PASS Bass filter · 8 low hits, 8 midrange attacks excluded
PASS Spectral detection · 16 antiphase pulses, bass/high isolation, 24–240 fps, reversed edges and trims
PASS Beat analysis · silent break, 2× speed, restored anchors, cancellation without edits
PASS Beat takes · 6 frame rates, input delay, cursor, undo, offset, merge, drag, reanalysis and JSON
PASS Offbeats · pulse vs accents, minimum gap and sensitivity
PASS compact layout · 12636 size, density, tab and track combinations, library search
PASS gallery · chronological order, album and media filters, duration, only unavailable slots
PASS template · 15264 samples, 6 frame rates, reverse, synced audio, clips, keys, transitions, beats, Match Cut, node timing
PASS template audio · 66,150 stereo frames match selected samples byte for byte, cancel
PASS ../../docs/nodes.json · {TOP=104, MATH=20, AUDIO=8, GEO=31} · 163 IDs · 986 static parameter slots
PASS ../../docs/nodes.ru.json · {TOP=104, MATH=20, AUDIO=8, GEO=31} · 163 IDs · 986 static parameter slots
PASS bands · 5 sample rates, 5 PCM layouts, 1024-sample vs 500 ms chunks, 30 ms and 5 s release, inverted stereo, seek
PASS clipped speed · 100 overshoots, weighted and stationary handles, 16384 keys
PASS gesture punch · 6 graph and 26 timeline shapes, sparse 40k frames · 26 retime shapes and source anchors
PASS HDR proof · x265 Main 8/10/12, PQ/HLG, timeline and TOP, CFR, 9 rates, stereo AAC clock & pitch
PASS Speed integration · 4 frame rates, both directions, split and trim, tempo sections, tap, linked mix and detach
PASS Stereo resampling and seek, off-phase 62 Hz + 8 kHz, bus pan, ducking, recovery, solo
PASS ControlCheck
PASS GLB hierarchy, mirroring, embedded PNG, UV, OPAQUE/MASK/BLEND, mesh operations, malformed chunks, sphere field and node bands
PASS archive storage · undo, timeline history, duplicate, library LUT, paused job and recheck after confirmation
PASS ZIP Timeline + Nodes, deduplication, LUT, GLSL, table, GLB, CRC, cancellation, path guards and rollback
PASS Android PCM · 5 rates, block boundaries, 8/16/24/32-bit and float, mono and stereo
PASS decode size · square crops, portrait crops, split alpha, unknown size, heap limits
PASS still image budget · alias accounting, oversized input, LRU and clear
PASS GPU planner · pass order, bypass, resolution, opacity, shared inputs, mode, dispatch bound
PASS frame cache · byte budget, LRU eviction, distinct owners, source, time, dimensions and off
PASS direct export · source edits, alpha, graph eligibility, reordered PTS, VFR, duplicates, retry progress
PASS Timeline catalog · 100 different outputs, 20 transition graphs
PASS Cut Edit layout · 1344 viewport/inspector settings, cursor, drag limits and A–B loops
PASS Fill and Fit · 750 crop anchor combinations, Canvas/OpenGL geometry
PASS Cut Edit invalid batches atomic, plain and reversed stutters retain adjacent frames
PASS Cut Edit velocity and repeats · 160 forward/reverse, trimmed clips, 3–64800 frames
PASS Cut Edit beat cuts · mixed tempo, stride, gaps, boundaries, tap deduplication
PASS Cut Edit ripple · insert, trim, delete, independent overlays and music
PASS Music markers · source selection, manual/auto merge, nudge, split, move, reverse, trim and erase
PASS Beat source clock · fractional taps, retime, reversal, reload and split boundaries
PASS Transients · bass, high and full mix, stereo antiphase, 24–240 FPS, 4x, reverse and trims
PASS Beat tuning · sensitivity, spacing, silence and sub-bin high-FPS pulse
PASS Twixtor scene cuts · 20 retime/trim/reverse cases, source order, split/reload, flash, whip, fades, separators, holds and cancel
PASS 1027 picture tracks, sound, sparse span reuse, lift and duplicate with JSON reload
PASS 42 Impact FX, 19 combos, 5 timing targets, A–B exclusive end and overlay reload
PASS sensor diagonals, 1134 layout combinations and playback-only preview adaptation
PASS forward streaming 120 frames via 12 indexed requests (decoder double)
PASS reverse streaming 120 frames via 12 indexed requests (decoder double)
PASS numeric rate input · decimal comma and point, ×, bounds and invalid text
PASS 616 fixed-speed edits · 24–120 fps, 0.05–16×, source frames, reverse, repeated edits, ripple, gaps and JSON reload
PASS partial-frame remainder, source-based playhead, trimmed reversed splits and curve replacement
PASS paired audio, beat positions, opt-out, duplicate sources and atomic conflict handling
PASS fixed-rate stereo resampling · 0.5×, 1.25×, 2×, 3×, 4× and 1×
PASS Timeline · 122/122 Fixed speed frames via preview and AdvancedExport
PASS Timeline · 288/288 Focus Lab frames via preview and AdvancedExport
PASS Timeline · 108/108 Edit library frames via preview and AdvancedExport
PASS Editing · 36 effects, alpha, fit/crop, split, tracking keys, seeks, bass and mix
PASS Timeline · 180/180 Tidal Shift frames via preview and AdvancedExport
PASS Timeline · 486/486 Signal Bloom frames via preview and AdvancedExport
PASS Timeline: history, presets, Tidal Shift, cuts, JSON, curves, masks, 16 effects, transition graphs, layers, LUT, tracking, beats and WAV sync
PASS Montage: edit, clocks, alpha, 8 transitions, portable project and 240/240 preview/normal/Turbo frames
PASS Beat, step patterns, particle presets, node duplication, 120/120 Pulse Garden frames, seeking and looping
PASS Animation curves, signals, bindings, history, JSON, 120/120 Orbit frames, seeking and draft isolation
PASS 1620 pictures CRC32 8e873c94
PASS 540 fisheye pictures incl. odd sizes and animated yaw
PASS 660 movie frames, bindings, temporal nodes, resize, UHD fallback
PASS Nodes output and card previews retain static branches, update live bindings and advance history
PASS export cache boundaries, history, animated bindings, resolution, source key and preview isolation
PASS stream pause, idempotent release, resume and API 27 exclusion
PASS indexed 3x fallback · 80 frames via 22 requests
PASS codec loop double · 24 out of 93 pictures presented at 4x, one start, seeks, exact fallback, release and cancel
PASS actual frame loader under artificial consumer backpressure
PASS square, portrait and 16:9 cover center crops through actual exporter, preserving authored Fit
PASS Turbo/normal exact frame timestamps, duration, rate/dimensions and settings
PASS MicroPython · explicit allow, UTF-8, 12 denied calls or failures, VM recovers after each
PASS Scripts · 9 actions, cuts plus two effects per beat, valid graphs, atomic rollback
PASS Python signals · 360/360 live vs baked, reverse seeks, six channels, audio mapping and zero Python calls on replay
PASS Timeline Python · export permission, animated FX, local frame offset, source project retained
PASS Python studio · no auto-run, dry run with chart, saved scripts + samples, stop, dynamic controls
PASS Python demos · GEO and Timeline, 8/8 identical live and baked frames including reverse seek
PASS Repeated cuts, one-frame pieces, overlapping in/out motion and trails
PASS Numeric trim and extension of reversed audio and video
PASS Graphic timing, masks, effect curves, legacy presets, unordered scenes and trimmed keys
PASS Audio transient, beat marker, reverse bands and high-FPS sampling
PASS Shake, Jerk & Drag and Digital · 18 first-frame hits, phase, sliders and transparent edges
PASS Drag blur · 144 angles and aspect ratios, direction, alpha-weighted smear
PASS Paste · compressed one-frame impacts and manual timing edits
PASS 19 distinct Cut Edit combos, isolated FX stack and A–B adjustment layer
PASS Animated Fill · left, center and right, opaque borders, 45 frames across cuts
PASS Impact timings · adjacent hits, exact silence, rescale on copy
PASS Impact FX · 42 distinct graphs, alpha, degenerate dimensions, seeks and timing
PASS Cut Edit preview/export equality across 3 cuts in a live effect
PASS Impact concurrency · 42 styles
PASS Impact fast path · 420 reference comparisons, seeks, custom curves, bindings, bypass, opacity and mix
PASS Timeline output ownership · adjustment layer, reuse after mutation and SDR fill
PASS active layers and original audio summation order across 1500 forward, reverse and random seeks
PASS 240/240 grouped frames against independent renders, transition handles, 0.25x, layered holds and dynamic guards
PASS static layer reused 39 times behind a moving foreground, 40/40 identical pictures
PASS A–B replay 32/32 hits with zero bitmap allocations, cache off, editor revision and size invalidation
PASS 300000 exact RGB interpolations and 420000 Composite checks across 21 blend modes
PASS AVC/HEVC stream eligibility, HDR, Main 10 exclusions and four orientation matrices
PASS Media3 frame loader · 415/415 timestamps at 59 fps in 10 uploads, retry ownership and progress, turbo=false
PASS Media3 frame loader · 415/415 timestamps at 59 fps in 10 uploads, retry ownership and progress, turbo=true
PASS Viewer · 30 timeline and 3 graph resolution cases, heap guard and project isolation
PASS Viewer · 777 frames, random runs, A–B priority, reverse seeks, edit/audio/quality invalidation
PASS Viewer · JPEG round-trip, partial cache, write failure, low RAM and storage reserve
PASS Viewer · 90 static frames stored as two pictures, exact cut boundary
PASS Viewer · 60/60 cached vs live frames with shake, no new source reads, full-size export unchanged
PASS Viewer scheduler · idle fill, no auto-start, A–B play, pause, clear, audio/export gates and stale callbacks
PASS shutter · animated 5×5 mesh, perspective and stabilization, rotated parent, split, 12×12 grid and alpha across strips
PASS range animator over 16 type presets, two lines, accents, skin tones, flags, ZWJ
PASS WarpCheck
PASS pause before first part · interrupted scan, saved scene, restart, recheck, bad source map
PASS checkpoint inputs · all bytes, pipes, interrupted scan, source replacement, restored original, disabled tracks, LUTs
PASS checkpoint policy · exact noise pixels across renderer change, decoder, thread isolation and legacy jobs
PASS export inspector · 513 pinch points, 2,000 rapid seeks and independent alpha preview for both project types
PASS raster crops · checked every pixel in two gradients at 1080×1920, 1080×1080, 1920×1080, plus timeline alpha
PASS checkpoint · modulated oscillator matches uninterrupted render for all 31 remaining frames
PASS export · graph + timeline RGBA PNG (262,656 random pixels), 8 rates, CRC + interruption, queue, crop
PASS insert Data View over clip · Composite order, shared CSV, local clock, seek
PASS GLB restore · 9775 vertices  ·  18176 △  ·  3 objects
PASS gyro-knot · 320x320 · 4 frames · 30 fps
PASS ridge-line · 320x180 · 5 frames · 30 fps
PASS phase-array · 320x240 · 5 frames · 30 fps
PASS signal-relay · 320x180 · 10 frames · 30 fps
PASS first-light · 45418 vertices  ·  89808 △  ·  1 objects
PASS north-ridge · archived MP4, 3 markers, beat grid and clip graph
PASS North Ridge · clip graph with 8 animated channels, table and speed map
PASS Sunset Line · portable Cut Edit, one MP4, four shots, 10 hits, tempo and ramps
PASS Pulse Cut spectral tracker · 120 BPM, 16/16 beats, 8 bass, 8 high
PASS Pulse Cut · six shots, three joins, 16/16 linked beats (8 bass and 8 high), editable impacts and sample-accurate stereo mix
PASS SKILL.md · 163 references · 9 projects reopened · 2 example renders
PASS SKILL.ru.md · 163 references · 9 projects reopened · 2 example renders
PASS SKILL.md · Trace project, all 120 tip positions and 112 graphic IDs
PASS 112 graphics · animation, transparency, audio, reload, landscape, square, portrait
PASS Repeater · row, grid, ring, spiral, stagger and rotation key
PASS Artwork · direct vector draw, reverse, freeze, parameter clock, layer opacity
PASS Motion · 24 loops, 17 in/out poses, path distance, placement, trail, split and seek
PASS Layer compositing, 12 blend modes, 4 matte modes, empty ranges and track insertion
PASS 16 motion paths, inverse stylus mapping, multi-stroke timing and chart validation
PASS Motion presets · retiming 31 to 61 frames, 30 to 24 FPS, trim, curves, bands, isolation
PASS Motion trace · paths to all eight brushes and back, trim, reverse, clock and transforms
PASS User scenes · capture, trim, weights, graph exclusion, matte remap, FPS adaptation, independent groups, atomic move, split, clone
PASS 26 easing options · endpoints, weighted Bezier, legacy interpolation
PASS Control points · simplify, hit-test, insert, edit, delete, smooth, close, reverse, reload
PASS 24 editable scenes · 3 aspect ratios, overlays, duplicate, muted tracks, matte references, atomic insert and append
PASS Timeline · 360/360 Kinetic frames via preview and AdvancedExport
PASS Timeline · 720/720 Motion Lab frames via preview and AdvancedExport
PASS MP4 h264 30 fps · 241 decoded frames match · 346 AAC packets match · two joins, interrupted/resumed, final one-frame part
PASS MP4 hevc 24 fps · 193 decoded frames match · 347 AAC packets match · two joins, interrupted/resumed, final one-frame part
PASS JNI stress · 36 scripts, 4152 calls, 2-node chain, 2160² canvas at 1/4, 1,800 frames × 2 baked once, 1,800/1,800 reverse samples, VM calls after bake 0
PASS offline guide · 163 × 2 nodes, 36 × 2 workflows, search, 30 downloads, 15 byte comparisons
~~~
