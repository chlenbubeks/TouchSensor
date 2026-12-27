# TouchSensor 1.61 · Проверка сборки

Установочный файл TouchSensor-1.61.apk, пакет com.nodeframe.mobile, versionCode 161. Минимальная версия Android 7.0, целевой API 35. Тип сборки debug. Сборка выполнена без запуска Android-эмулятора или телефона.

## Что проверено

- Исходники собраны в рабочей папке и после распаковки ZIP в чистый каталог. Архив содержит 383 файла. Запущены Gradle assembleDebug, :app:lintDebug и :app:assembleDebugAndroidTest. Android Lint выявил 35 предупреждений и 0 ошибок. При чистой сборке javac также выдал два предупреждения о недоступной аннотации AndroidX RestrictTo.Scope.LIBRARY_GROUP и напоминание об устаревших API.
- Содержимое APK совпало с рабочей сборкой по всем 111 файлам. Подпись APK проверена apksigner и совпала с подписью TouchSensor 1.6. Проверены выравнивание zipalign на 16 КиБ, четыре ABI, таблицы JNI и содержимое приложения. Тестовые классы исключены из основного APK.
- Встроенный проект Sunset Line совпадает с файлом проекта. Исходное видео переподключено при чтении архива. На JVM проверены 240 кадров экспорта и 240 кадров предпросмотра с перемоткой назад. Повторная сборка MP4 теми же инструментами из распакованных исходников совпала побайтово. Формат H.264, 720 × 1280 при 30 кадрах/с. Пример длится восемь секунд и не содержит звука.
- У автономного HTML-справочника проверена работа поиска на двух языках. Для каждого языка проверены 30 инструкций и 162 типа нод. Проверены 24 действия скачивания и совпадение всех 12 вложений с исходными файлами.
- Проверки на компьютере прошли успешно. Ниже приведены 91 строк PASS из журнала.

## Что осталось проверить на реальном устройстве

Вращение окна, жесты на конкретном экране, аудиозадержку, скорость обработки и работу аппаратных кодеков. Android-сценарий cut скомпилирован. Сценарий включает разметку битов, отмену жеста и проверку акцента при возврате в горизонтальный режим. На Android тест не запускался. Тесты кадра на хосте используют код TouchSensor с адаптерами для Java2D и FFmpeg. Изображение и производительность на телефоне могут отличаться.

## Результаты хоста

- PASS Export folder: restore, names, recording, rollback, revocation and access ownership
- PASS ../../docs/nodes.json · {TOP=104, MATH=19, AUDIO=8, GEO=31} · 162 IDs · 980 static parameter slots
- PASS ../../docs/nodes.ru.json · {TOP=104, MATH=19, AUDIO=8, GEO=31} · 162 IDs · 980 static parameter slots
- PASS bands · 5 sample rates, 5 PCM layouts, 1024-sample vs 500 ms chunks, 30 ms and 5 s release, inverted stereo, seek
- PASS clipped speed · 100 overshoots, weighted and stationary handles, 16384 keys
- PASS gesture punch · 6 graph and 26 timeline shapes, sparse 40k frames · 26 retime shapes and source anchors
- PASS HDR proof · x265 Main 8/10/12, PQ/HLG, timeline and TOP, CFR, 9 rates, stereo AAC clock & pitch
- PASS Speed integration · 4 frame rates, both directions, split and trim, tempo sections, tap, linked mix and detach
- PASS Stereo resampling and seek, off-phase 62 Hz + 8 kHz, bus pan, ducking, recovery, solo
- PASS ControlCheck
- PASS GLB hierarchy, mirroring, embedded PNG, UV, OPAQUE/MASK/BLEND, mesh operations, malformed chunks, sphere field and node bands
- PASS archive storage · undo, timeline history, duplicate, library LUT, paused job and recheck after confirmation
- PASS ZIP Timeline + Nodes, deduplication, LUT, GLSL, table, GLB, CRC, cancellation, path guards and rollback
- PASS Android PCM · 5 rates, block boundaries, 8/16/24/32-bit and float, mono and stereo
- PASS decode size · square crops, portrait crops, split alpha, unknown size, heap limits
- PASS still image budget · alias accounting, oversized input, LRU and clear
- PASS GPU planner · pass order, bypass, resolution, opacity, shared inputs, mode, dispatch bound
- PASS frame cache · byte budget, LRU eviction, distinct owners, source, time, dimensions and off
- PASS direct export · source edits, alpha, graph eligibility, reordered PTS, VFR, duplicates, retry progress
- PASS Timeline catalog · 100 different outputs, 20 transition graphs
- PASS Cut Edit layout · 1344 viewport/inspector settings, cursor, drag limits and A–B loops
- PASS Fill and Fit · 750 crop anchor combinations, Canvas/OpenGL geometry
- PASS Cut Edit invalid batches atomic, plain and reversed stutters retain adjacent frames
- PASS Cut Edit velocity and repeats · 160 forward/reverse, trimmed clips, 3–64800 frames
- PASS Cut Edit beat cuts · mixed tempo, stride, gaps, boundaries, tap deduplication
- PASS Cut Edit ripple · insert, trim, delete, independent overlays and music
- PASS Timeline · 288/288 Focus Lab frames via preview and AdvancedExport
- PASS Timeline · 108/108 Edit library frames via preview and AdvancedExport
- PASS Editing · 36 effects, alpha, fit/crop, split, tracking keys, seeks, bass and mix
- PASS Timeline · 180/180 Tidal Shift frames via preview and AdvancedExport
- PASS Timeline · 486/486 Signal Bloom frames via preview and AdvancedExport
- PASS Timeline: history, presets, Tidal Shift, cuts, JSON, curves, masks, 16 effects, transition graphs, layers, LUT, tracking, beats and WAV sync
- PASS Montage: edit, clocks, alpha, 8 transitions, portable project and 240/240 preview/normal/Turbo frames
- PASS Beat, step patterns, particle presets, node duplication, 120/120 Pulse Garden frames, seeking and looping
- PASS Animation curves, signals, bindings, history, JSON, 120/120 Orbit frames, seeking and draft isolation
- PASS 1620 pictures CRC32 8e873c94
- PASS 540 fisheye pictures incl. odd sizes and animated yaw
- PASS 660 movie frames, bindings, temporal nodes, resize, UHD fallback
- PASS export cache boundaries, history, animated bindings, resolution, source key and preview isolation
- PASS actual frame loader under artificial consumer backpressure
- PASS square, portrait and 16:9 cover center crops through actual exporter, preserving authored Fit
- PASS Turbo/normal exact frame timestamps, duration, rate/dimensions and settings
- PASS Repeated cuts, one-frame pieces, overlapping in/out motion and trails
- PASS Numeric trim and extension of reversed audio and video
- PASS Graphic timing, masks, effect curves, legacy presets, unordered scenes and trimmed keys
- PASS Audio transient, beat marker, reverse bands and high-FPS sampling
- PASS Paste · compressed one-frame impacts and manual timing edits
- PASS 10 distinct Cut Edit combos, isolated FX stack and A–B adjustment layer
- PASS Animated Fill · left, center and right, opaque borders, 45 frames across cuts
- PASS Impact timings · adjacent hits, exact silence, rescale on copy
- PASS Impact FX · 24 distinct graphs, alpha, degenerate dimensions, seeks and timing
- PASS Cut Edit preview/export equality across 3 cuts in a live effect
- PASS shutter · animated 5×5 mesh, perspective and stabilization, rotated parent, split, 12×12 grid and alpha across strips
- PASS range animator over 16 type presets, two lines, accents, skin tones, flags, ZWJ
- PASS WarpCheck
- PASS pause before first part · interrupted scan, saved scene, restart, recheck, bad source map
- PASS checkpoint inputs · all bytes, pipes, interrupted scan, source replacement, restored original, disabled tracks, LUTs
- PASS checkpoint policy · exact noise pixels across renderer change, decoder, thread isolation and legacy jobs
- PASS export inspector · 513 pinch points, 2,000 rapid seeks and independent alpha preview for both project types
- PASS raster crops · checked every pixel in two gradients at 1080×1920, 1080×1080, 1920×1080, plus timeline alpha
- PASS checkpoint · modulated oscillator matches uninterrupted render for all 31 remaining frames
- PASS export · graph + timeline RGBA PNG (262,656 random pixels), 8 rates, CRC + interruption, queue, crop
- PASS insert Data View over clip · Composite order, shared CSV, local clock, seek
- PASS GLB restore · 9775 vertices  ·  18176 △  ·  3 objects
- PASS gyro-knot · 320x320 · 4 frames · 30 fps
- PASS ridge-line · 320x180 · 5 frames · 30 fps
- PASS phase-array · 320x240 · 5 frames · 30 fps
- PASS signal-relay · 320x180 · 10 frames · 30 fps
- PASS first-light · 45418 vertices  ·  89808 △  ·  1 objects
- PASS north-ridge · archived MP4, 3 markers, beat grid and clip graph
- PASS North Ridge · clip graph with 8 animated channels, table and speed map
- PASS Sunset Line · portable Cut Edit, one MP4, four shots, 10 hits, tempo and ramps
- PASS SKILL.md · 162 references · 9 projects reopened · 2 example renders
- PASS SKILL.ru.md · 162 references · 9 projects reopened · 2 example renders
- PASS SKILL.md · Trace project, all 120 tip positions and 112 graphic IDs
- PASS 112 graphics · animation, transparency, audio, reload, landscape, square, portrait
- PASS Repeater · row, grid, ring, spiral, stagger and rotation key
- PASS Artwork · direct vector draw, reverse, freeze, parameter clock, layer opacity
- PASS Motion · 24 loops, 17 in/out poses, path distance, placement, trail, split and seek
- PASS Layer compositing, 12 blend modes, 4 matte modes, empty ranges and track insertion
- PASS 16 motion paths, inverse stylus mapping, multi-stroke timing and chart validation
- PASS Motion presets · retiming 31 to 61 frames, 30 to 24 FPS, trim, curves, bands, isolation
- PASS Motion trace · paths to all eight brushes and back, trim, reverse, clock and transforms
- PASS User scenes · capture, trim, weights, graph exclusion, matte remap, FPS adaptation, independent groups, atomic move, split, clone
- PASS 26 easing options · endpoints, weighted Bezier, legacy interpolation
- PASS Control points · simplify, hit-test, insert, edit, delete, smooth, close, reverse, reload
- PASS 24 editable scenes · 3 aspect ratios, overlays, duplicate, muted tracks, matte references, atomic insert and append
- PASS Timeline · 360/360 Kinetic frames via preview and AdvancedExport
- PASS Timeline · 720/720 Motion Lab frames via preview and AdvancedExport
- PASS MP4 h264 30 fps · 241 decoded frames match · 346 AAC packets match · two joins, interrupted/resumed, final one-frame part
- PASS MP4 hevc 24 fps · 193 decoded frames match · 347 AAC packets match · two joins, interrupted/resumed, final one-frame part
