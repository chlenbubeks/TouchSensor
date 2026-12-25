# TouchSensor 1.6 · Результаты проверки

Сборка Android Debug, пакет `com.nodeframe.mobile`, код 160. Минимальная версия Android 7.0 (API 24), целевая версия Android 15 (API 35). Для установки поверх выданной здесь версии 1.5 подходит та же подпись. Перед обновлением сохрани копию важных проектов.

## Что проверено

| Проверка | Результат |
| --- | --- |
| Готовый ZIP исходников | 361 файл. Архив распакован в пустой каталог. Сверены все файлы с рабочей копией. Gradle выполнил 69 задач, включая `assembleDebug`, `:app:lintDebug` и `:app:assembleDebugAndroidTest`. |
| Содержимое APK | Все 108 распакованных элементов основной сборки совпали побайтно с файлами APK из рабочего проекта. В том числе 19 ресурсов примеров. Отдельно проверены DEX и отсутствие классов тестового пакета. |
| Android Lint | 0 ошибок и 35 предупреждений. Среди них рекомендации по доступности, совместимости API, локализации, векторной иконке, режиму экрана и проверке свободного места. Компилятор также сообщил о двух предупреждениях для аннотации `RestrictTo.Scope.LIBRARY_GROUP`. |
| Подпись и библиотеки | `apksigner verify` подтвердил v2 и соответствие сертификату 1.5. `zipalign -c -P 16 4` прошёл для обоих пакетов. Сверены 12 библиотек и 48 сегментов ELF LOAD. Для arm64-v8a, armeabi-v7a, x86 и x86_64 проверены одинаковые 11 экспортируемых JNI-методов. |
| JVM | 78 строк PASS. В том числе воспроизведение, привязки, слои, монтаж, импорт, повторные открытия, сдвиги времени, цвет, трекинг и звук. Вызовы Android частично заменены тестовыми реализациями. |
| Пауза | Прерывание при чтении источника сохраняет задание без готовых кадров. После завершённой проверки подмена байтов в середине файла блокирует продолжение. Проверены повторный запуск, обрыв части, повреждение записи, кэш звука и GLB, смена движка и декодера, повторный рендер истории эффектов. |
| Стыки видео | Для H.264 при 30 FPS совпал 241 декодированный кадр и 346 пакетов AAC, для HEVC при 24 FPS — 193 кадра и 347 пакетов AAC. В обоих случаях две склейки, прерывание, продолжение и часть длиной в один кадр. |
| Кадрирование и альфа | Проверены все пиксели двух градиентов при 1080×1920, 1080×1080 и 1920×1080. Отдельно проверены 262 656 случайных пикселей PNG, прозрачные паузы и прямой альфа-канал. |
| Геометрия и движение | На двух синтетических примерах 320×192 максимальная ошибка компоненты координаты угла составила 0,324 и 0,084 пикселя. Результат зависит от текстуры, движения и перекрытий. Загружены модели Gyro Knot и First Light. |
| Графический движок | 7 групп Vulkan на программном драйвере SwiftShader, 12 групп чтения видео FFmpeg, 18 групп интеграции Java и нативных модулей. Проверены 21 режим Composite в обоих порядках и 65 536 пар байтов. Часть проверок пересекается с JVM. |
| Руководства | 161 тип нод, 968 статических параметров, 8 загрузок полных проектов на каждом языке. Тест DOM открыл все карточки и 23 сценария на обоих языках, проверил 22 маршрута скачивания и точное совпадение 11 встроенных файлов. |
| Примеры | Все шесть проектов упакованы в APK. В комплекте отдельно проверены пять роликов по 180 разных кадров при 30 FPS и 180 изображений RGBA8. Проверено совпадение видеоклипа внутри North Ridge с First Light. |

## Ограничения проверки

Android-эмулятор и физический телефон не использовались. Приложение и отдельный тестовый APK скомпилированы. На телефоне остаётся проверить реальные жесты, ориентацию, выбор файлов и папки, датчики, звук, работу поверх экрана, фоновый сервис, уведомления, энергосбережение, MediaCodec, MediaMuxer и скорость GPU.

Тест стыков использует код сборки пакетов TouchSensor, настоящий битовый поток FFmpeg, тестовую реализацию чтения пакетов и Java-контейнер MP4 из Media3. До записи проверяются временные метки, затем они приводятся к шкале 48 000 отсчётов/с используемой версии Media3. При экспорте на Android приложение проверяет готовое видео системным MediaExtractor перед публикацией.

Тесты HDR проверяют допуск монтажа, часы, признаки HDR и фактическую глубину цвета по данным HEVC 8/10/12 бит. Сохранение HDR ограничено поддерживаемыми монтажами, материалом PQ или HLG, совместимой аппаратной цепочкой и Android 13+. Обычные MP4 и PNG используют 8 бит. Импорт GLB предназначен для статических треугольных моделей со встроенными текстурами PNG или JPEG.

## Контрольные суммы SHA-256

- APK `f002690041d42952c97c8c979de3e13368a2018ed7a1470250caf2ec2594bb50`
- Исходники `c8f890f81668cefbd92327ed03a6da78a2bf7c6cd2f39cef6f2f53d354cb885c`
- Сертификат `cfd3c3a9eb46542c143b2d062914c4724bc92fd66123dde9606a7069dd486f3e`

## Вывод тестов

### Сборка и упаковка

```text
PASS identical signer to 1.5 cfd3c3a9eb46542c143b2d062914c4724bc92fd66123dde9606a7069dd486f3e
PASS alignment app-debug.apk 26707432
PASS alignment app-debug-androidTest.apk 25578
PASS Android 24–35 manifest targets, version 1.6 (160)
PASS source matches workspace and unpacked build root 361
PASS native library bytes, 48 aligned ELF LOAD segments, 11 JNI symbols per ABI
PASS all 19 example assets
PASS DEX feature classes and licenses, test harness excluded
PASS transferred the clean APK and documentation
```

### Регрессионные проверки JVM, Java2D и стыков MP4

```text
PASS Export folder: restore, names, recording, rollback, revocation and access ownership
PASS ../../docs/nodes.json · {TOP=103, MATH=19, AUDIO=8, GEO=31} · 161 IDs · 968 static parameter slots
PASS ../../docs/nodes.ru.json · {TOP=103, MATH=19, AUDIO=8, GEO=31} · 161 IDs · 968 static parameter slots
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
PASS Timeline catalog · 100 different outputs, 8 transition graphs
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
Plane at 320x192, max component error 0.324 px
Plane at 320x192, max component error 0.084 px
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
PASS SKILL.md · 161 references · 8 projects reopened · 2 example renders
PASS SKILL.ru.md · 161 references · 8 projects reopened · 2 example renders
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

### Vulkan на SwiftShader

```text
PASS 17x9 flip, pixelate, LUT and 24 blur cases
PASS 1x1 flip, pixelate, LUT and 24 blur cases
PASS 307x149 flip, pixelate, LUT and 24 blur cases
PASS 512x512 flip, pixelate, LUT and 24 blur cases
PASS 53x193 flip, pixelate, LUT and 24 blur cases
PASS premultiplied alpha, Level, Invert, Posterize, Alpha Levels, FP16 accumulation
PASS transform, bilinear, four border modes, edge, monochrome, threshold, HSV, chroma key
```

### Декодирование FFmpeg на Linux

```text
PASS prores 24 frames, reverse, random seek
PASS ffv1 24 frames, reverse, random seek
PASS huffyuv 24 frames, reverse, random seek
PASS h264 24 frames, reverse, random seek
PASS vp9 24 frames, reverse, random seek
PASS qtrle 24 frames, reverse, random seek
PASS rawvideo 24 frames, reverse, random seek
PASS ffvhuff 24 frames, reverse, random seek
PASS mjpeg 24 frames, reverse, random seek
PASS png 24 frames, reverse, random seek
PASS hevc 24 frames, reverse, random seek
PASS dnxhd 24 frames, reverse, random seek
```

### Вызовы из Java в нативные модули

```text
PASS Android PCM · 5 rates, block boundaries, 8/16/24/32-bit and float, mono and stereo
PASS decode size · square crops, portrait crops, split alpha, unknown size, heap limits
PASS still image budget · alias accounting, oversized input, LRU and clear
PASS GPU planner · pass order, bypass, resolution, opacity, shared inputs, mode, dispatch bound
PASS frame cache · byte budget, LRU eviction, distinct owners, source, time, dimensions and off
PASS direct export · source edits, alpha, graph eligibility, reordered PTS, VFR, duplicates, retry progress
PASS C++ blur · 24 pixel-exact comparisons to Java, including 4 borders and transparency
PASS C++ grade · curves and nine pixel-exact grading cases with alpha, odd blocks and 3D LUTs
PASS JNI decoder · repeated pictures, bounded file slices, descriptor lifetime, rotation, alpha, seek and scaling
PASS Timeline stereo · 10 stereo containers, 48 → 44.1 kHz, distinct tones, mono, cancellation and absent track
PASS Java → Vulkan · complete 6-pass graphs with LUT fusion, color LUTs, odd sizes, padded scanlines, alpha fallback
PASS Timeline · merged effect cards, audio binding, blend boundaries and disabled cards
PASS Java → FP16 · 13 nodes, CPU comparisons and affine mapping
PASS Vulkan sources · 4 noise algorithms, full-size grid, 4 ramps, constant, fractional source → effect
PASS GPU joins · 21 Composite modes in both layer orders, 6 pair TOPs, 16 Lookup cases, legacy fallback
PASS Auto compositing · all 65,536 byte pairs, 21 modes both orders, 6 pair TOPs, LUT fusion and alpha fallback
PASS Chroma Drift · 6 frames at 259 × 259, 8 Vulkan passes per frame, repeatable seeks
PASS built-in comparison · 960x540, Auto pixel-identical and FP16 within two codes
```

### Автономный справочник

```text
PASS offline guide · 161 × 2 nodes, 23 × 2 workflows, search, 22 downloads, 11 byte comparisons
```

