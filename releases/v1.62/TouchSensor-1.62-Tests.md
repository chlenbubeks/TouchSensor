# TouchSensor 1.62 · Отчёт о проверках

## Что проверено

- Локальная сборка и сборка из распакованного архива исходников прошли. Использовались JDK 17, Android SDK 35 и `./gradlew --offline --max-workers=2 assembleDebug :app:lintDebug :app:assembleDebugAndroidTest`.
- Установщик `com.nodeframe.mobile`, versionCode 162, минимальная версия Android 7.0. Подпись APK v2 проверена. Сертификат совпадает с 1.61. В архив исходников не включены ключи. Сборка своим ключом требует совпадения сертификатов для установки поверх этой версии.
- Android Lint сообщил `0 errors, 36 warnings`. В числе предупреждений есть доступность элементов, направления текста и конструкторы кастомных представлений.
- В журнале проверок на компьютере 108 строк PASS. Тестовый APK собран. Телефон и эмулятор не использовались. Остаются проверки MediaCodec, работы датчика, сенсорных жестов, памяти и нагрева на реальном устройстве.
- Для слоёв проверены создание и чтение проекта с 1 027 видеодорожками и двумя аудиодорожками. Это тест структуры проекта. Одновременное воспроизведение стольких видео на телефоне не измерялось.
- В тесте последовательной подачи 120 кадров потребовались 22 обращения к имитатору индексного декодера при прямом и обратном ходе. Реальное время аппаратного декодирования этим тестом не определяется.
- В демо Pulse Cut определены все 16 контрольных ударов, 8 басовых и 8 высоких. Поиск склеек на Coast07 из примера Sunset Line нашёл все 3 смены плана на кадрах 76, 152 и 228 при чувствительности 50. Точность на живой музыке, длинных замедлениях и переходах может отличаться.
- Из APK и отдельного архива можно открыть один и тот же Pulse Cut. Ролик длится 8 с, 720 × 1280, 30 FPS, видео H.264, звук AAC. Проверены 240 кадров рендера в сравнении с предпросмотром в обратном порядке.
- Автономный HTML-справочник проверен на обоих языках. Доступны 162 ноды, 980 полей, 36 упражнений и 8 проектов. Все 13 вложений побайтно совпали с исходными файлами.

## Измерения времени

**Sunset Line, 1.61 → 1.62.** 16,14 с → 10,58 с. Время сократилось на 34,5 %. Все шесть MP4 имеют одинаковую контрольную сумму. Проект, исходник и код теста одинаковы. Прошлая версия собрана из архива 1.61, текущая из поставляемого кода.

**Pulse Cut, первая реализация 1.62 → оптимизированная 1.62.** 14,58 с → 10,15 с. Время сократилось на 30,3 %. MP4 совпали побайтно. В 1.61 ещё нет новых эффектов этого проекта. Прямое сравнение версий приведено для Sunset Line.

Оба опыта проведены на компьютере. Для каждого прогона использовалась отдельная JVM с классами приложения и адаптером Java2D. Измерялось время обработки 240 кадров с кодированием FFmpeg libx264 veryfast, CRF 16, 2 потока. В Pulse Cut также включено кодирование AAC. Кадры заранее декодированы в RGB. Контрольный обратный просмотр вынесен за пределы замера. Указаны средние времена, а не прогноз скорости конкретного телефона.

Порядок запусков и сокращённые SHA-256 файлов MP4 приведены ниже.

```
161 15971 ms 315e535eb37cbfb9
162 10442 ms 315e535eb37cbfb9
162 10356 ms 315e535eb37cbfb9
161 16477 ms 315e535eb37cbfb9
161 15973 ms 315e535eb37cbfb9
162 10931 ms 315e535eb37cbfb9
prior 15343 ms 84b4ea8712539492
final 10568 ms 84b4ea8712539492
final 9742 ms 84b4ea8712539492
prior 13809 ms 84b4ea8712539492
```

Отдельно проверены операции Impact FX на синтетическом кадре 720 × 1280. Приведены медианы 15 измерений на двух ядрах для чернового и оптимизированного вариантов 1.62. Сравнивались и значения пикселей. Время на каждый эффект нельзя переносить на весь экспорт.

```
JOLT 50.10 ms -> 18.92 ms = 2.65x 71645bd5
RGB 76.79 ms -> 10.64 ms = 7.22x 85921603
LASER 39.23 ms -> 24.42 ms = 1.61x 38d97990
BASS 50.69 ms -> 20.25 ms = 2.50x a91792b6
JUGG 158.89 ms -> 53.21 ms = 2.99x 147bd3b8
DRAG_EDIT 222.38 ms -> 90.65 ms = 2.45x 67808fe8
JERK 228.60 ms -> 46.80 ms = 4.89x b85ca536
```

## Контроль комплекта

```
PASS identical signer to 1.61 cfd3c3a9eb46542c143b2d062914c4724bc92fd66123dde9606a7069dd486f3e
PASS alignment app-debug.apk 41361489
PASS alignment app-debug-androidTest.apk 31966
PASS Android 24–35 manifest targets, version 1.62 (162)
PASS source matches workspace and unpacked build root 401
Clean vs incremental APK 112 entries 0 differences []
PASS native library bytes, 48 aligned ELF LOAD segments, 11 JNI symbols per ABI
PASS all 21 example assets
PASS DEX feature classes and licenses, test harness excluded
PASS transferred the clean APK and documentation
```

## Проверки на компьютере

Команды и зависимости описаны в `tools/export-check/README.md`. Для повторения основного прогона после сборки укажи путь к JAR библиотеки JSON и включи дополнительные проверки.

```bash
export JSON_JAR=/path/to/android-json-0.0.20131108.vaadin1.jar
PULSE_CHECK=1 PULSE_OUT="$PWD/build/pulse" SPLICE_CHECK=1 bash tools/export-check/run.sh
```

В тестах вычислений используются программные замены Android Graphics и отдельных вызовов медиа-API. Тесты сборки сегментов работают с реальными потоками H.264, HEVC и AAC. Чек-лист для проверки на телефоне — `tools/export-check/PHONE-CHECKS.md`.

```
PASS Export folder: restore, names, recording, rollback, revocation and access ownership
PASS ../../docs/nodes.json · {TOP=104, MATH=19, AUDIO=8, GEO=31} · 162 IDs · 980 static parameter slots
PASS ../../docs/nodes.ru.json · {TOP=104, MATH=19, AUDIO=8, GEO=31} · 162 IDs · 980 static parameter slots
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
PASS forward streaming 120 frames via 22 indexed requests (decoder double)
PASS reverse streaming 120 frames via 22 indexed requests (decoder double)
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
PASS export cache boundaries, history, animated bindings, resolution, source key and preview isolation
PASS actual frame loader under artificial consumer backpressure
PASS square, portrait and 16:9 cover center crops through actual exporter, preserving authored Fit
PASS Turbo/normal exact frame timestamps, duration, rate/dimensions and settings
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
PASS Pulse Cut · six shots, three joins, 16/16 linked beats (8 bass and 8 high), editable impacts and sample-accurate stereo mix
PASS Pulse Cut · 240 exported frames vs. 240 reverse-seek previews
PASS SKILL.md · 162 references · 9 projects reopened · 2 example renders
PASS SKILL.ru.md · 162 references · 9 projects reopened · 2 example renders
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
```
