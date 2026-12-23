# TouchSensor 1.5 · Проверка сборки

Сборка Android Debug для `com.nodeframe.mobile`, код версии 150. Минимальная система — Android 7.0, API 24. Целевая версия API 35.

## Что проверено

| Проверка | Результат |
| --- | --- |
| Сборка из исходников | Архив из 273 файлов распакован в чистый каталог. Gradle выполнил `assembleDebug` и `:app:lintDebug`. |
| Android Lint | 0 ошибок, 34 предупреждения. Они включают замечания по доступности, локализации, фиксированной ориентации и использованию внутреннего API в ScreenSessionService. |
| Подпись | `apksigner verify` подтвердил подпись v2. Пакет и сертификат совпадают со сборкой 1.41, код версии увеличен с 141 до 150. Установка поверх другой подписи не поддерживается Android. |
| Библиотеки | Четыре архитектуры и три модуля на каждую. По 11 нативных JNI-методов на архитектуру. Пересборка модуля рендера, растеризатора и обёртки кодеков из ZIP с собранными архивами FFmpeg дала идентичные 12 библиотек. Все они совпали с файлами внутри APK. |
| Выравнивание | `zipalign -c -P 16 4` пройден. У всех сегментов LOAD проверено выравнивание 16 КБ. |
| JVM | 43 группы с результатом PASS. Среди них графы, перемотка, кэши, монтаж, ключевые кадры, стерео, обратный ход, резервные пути, разрешения на папку экспорта и очередь кадров. |
| Vulkan | 7 групп на Linux, в том числе 120 комбинаций размытия. Валидатор SPIR-V принял все программы для Vulkan 1.0. |
| Связка Java и C++ | 18 групп с результатом PASS, включая часть общих JVM-проверок. Проверены реальные вызовы JNI, байтовые таблицы, FP16, фильтрация, альфа, порядок слоёв и графы Timeline. |
| Composite | Для 21 режима проверены прямой и обратный порядок, а также шесть отдельных нод смешивания. В «Авто» контрольные результаты совпали с CPU на всех 65 536 парах байтов. Для прозрачных входов проверен переход на стандартную обработку. |
| FFmpeg | Проверены 12 видеодекодеров на последовательном чтении, случайных переходах и обратном ходе. Отдельно проверены поворот, прозрачность, диапазоны файлового дескриптора и повторное использование кадра. |
| Стерео | Десять стереофайлов с тонами 440 и 1200 Гц. Проверены каналы, преобразование 48 → 44,1 кГц, моно, файл без звука и отмена. Резервный преобразователь PCM проверен на пяти частотах дискретизации и пяти представлениях отсчётов. |
| Chroma Drift | Реальный граф из JSON отрисовал 180 разных кадров по восемь проходов Vulkan. MP4 целиком декодирован и проверен через ffprobe. H.264, BT.709, 1080 × 1080, 30 кадров/с, ровно 6 секунд, без звуковой дорожки. |

Для проверки использовались Linux, JVM, C++ и программный драйвер Vulkan SwiftShader. Для системных классов Android в тестах использованы стендовые реализации. Демо закодировано настольным FFmpeg. Android-эмулятор не запускался. Установку, реальные драйверы GPU, Android MediaCodec, фоновый экспорт при блокировке экрана и скорость на физическом смартфоне эта проверка не охватывает.

## Как оценить на телефоне

1. В **Настройки → Движок рендера** нажми **Сравнить CPU и Vulkan**. Тест прогревает обработчики и показывает медиану пяти кадров 960 × 540 с учётом передачи пикселей. Для «Авто» ожидается совпадение. В FP16 дробные значения сохраняются до финального округления.
2. Выбери **Высокая точность · Vulkan FP16**, нажми **Применить** и открой **Проекты → Примеры → Chroma Drift · Nodes**. Перемотай вперёд и назад. После воспроизведения проверь счётчики в настройках движка.
3. Для сравнения скорости используй один и тот же проект, FPS, разрешение, кодек и битрейт. Сравни время после прогрева. Отдельно проверь экспорт 16:9 в квадрат с заполнением кадра и два канала стереозаписи.
4. **Прямой экспорт через GPU · бета** выключен по умолчанию. Для первой проверки подойдёт проект Nodes с одним SDR-видео H.264 или HEVC, с теми же размером, частотой и длительностью. Включи «Авто» и оптимизированный экспорт. Если условия не соблюдены, приложение перейдёт на обычный путь. Счётчик `Surface` показывает, использовался ли прямой путь.

## Размер и целостность

APK занимает 22 815 755 байт, примерно 22,8 МБ. Из них 15,27 МБ занимают библиотеки кодеков сразу для четырёх архитектур. Размер APK не определяет разрешение, битрейт и скорость экспорта.

- SHA-256 APK `e8cfbe8f468242d9a8d78634e5894a8fc942d0c6520aa97ea0e5c2c3a4ee5c1d`
- SHA-256 исходников `ebfcaa67051bd7377fab5f65db791e544644c9c20663460a10aa5d43324b49b7`
- SHA-256 сертификата `cfd3c3a9eb46542c143b2d062914c4724bc92fd66123dde9606a7069dd486f3e`

Ниже перечислены итоговые строки тестовых запусков из распакованного архива. Библиотеки FFmpeg собраны из включённого архива исходников. Английское руководство по сборке находится в `ENGINE.md`.

### JVM

```text
PASS Export folder: restore, names, recording, rollback, revocation and access ownership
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
```

### Vulkan

```text
PASS 17x9 flip, pixelate, LUT and 24 blur cases
PASS 1x1 flip, pixelate, LUT and 24 blur cases
PASS 307x149 flip, pixelate, LUT and 24 blur cases
PASS 512x512 flip, pixelate, LUT and 24 blur cases
PASS 53x193 flip, pixelate, LUT and 24 blur cases
PASS premultiplied alpha, Level, Invert, Posterize, Alpha Levels, FP16 accumulation
PASS transform, bilinear, four border modes, edge, monochrome, threshold, HSV, chroma key
```

### FFmpeg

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

### JNI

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
