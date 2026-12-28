# TouchSensor 1.65 · Проверка сборки

## Что проверено

Сборка для Android из распакованного архива исходников. Все 427 файлов сверены с рабочей копией. Задачи Gradle прошли на компьютере. Эмулятор и телефон не использовались. Тестовый APK Android собран, инструментальные тесты на устройстве не запускались.

- Пакет `com.nodeframe.mobile`, код 165, версия 1.65. Минимальный API 24, целевой API 35. Подпись APK v2 совпадает с debug 1.64.
- Android Lint выдал 0 ошибок и 39 предупреждений. Среди них фиксированная ориентация, доступность жестов, выравнивание текста и строковые ресурсы.
- Проверены 12 нативных библиотек для четырёх архитектур, выравнивание сегментов ELF и APK по 16 КиБ, символы JNI, лицензии и 22 примера. В APK есть разрешения на чтение медиаданных и частичный доступ Android 14+. Новые экраны закрыты для запуска другими приложениями.
- Выдан APK чистой сборки. Из 113 файлов в нём один отличается от инкрементальной сборки побайтно. У `classes3.dex` совпадают описания классов и вывод дизассемблера после удаления адресов расположения кода.
- В основном журнале 129 строк с результатом PASS. Проверка 12 636 комбинаций размеров и параметров интерфейса выполнялась по расчётам разметки. Проверены сортировка галереи, папки, фильтры, даты, поиск проектов, пропуски и повторная привязка файлов.
- Проверены 15 264 позиции исходника при 24, 25, 30, 59, 60 и 120 кадрах в секунду, включая реверс, сохранение, синхронизацию, биты, ключи и переходы. Для Audio File In сверены побайтно 66 150 стереокадров PCM и проверена отмена.
- Предпросмотр и путь AdvancedExport на JVM совпали на 2264 кадрах семи тестовых проектов. На компьютере отдельно проверена склейка реальных пакетов H.264, HEVC и AAC с помощью FFmpeg и AndroidX.

## Дополнительный тест Match Cut

Для шаблона на 7 секунд в каждое визуальное место подставлен синтетический видеоряд с различимыми кадрами. В аудиокэш подставлена стереопоследовательность с четырьмя уровнями сигнала на отрезке 01:04–01:08 и другим сигналом за его пределами. После подгонки и повторного чтения JSON сравнены все 210 кадров на тестовом растре 96 × 54. Начальные 70 кадров дополнительно проверены по значениям пикселей. В семисекундном WAV проверена длина 308 700 стереокадров и оба канала в середине каждого из 210 видеокадров.

Это проверка вычислений редактора с тестовыми реализациями Android и Java2D. Она не подтверждает работу декодера, системного запроса разрешений, касаний и MediaCodec на конкретном телефоне.

## Быстрая проверка на телефоне

1. Открой «Примеры → Match Cut», выбери первое место и видео длиннее 68 секунд. Проверь «Недавние», папки и кнопку «Файлы». На Android 14+ попробуй ограниченный доступ.
2. Укажи «От» 01:04 и «До» 01:08. Посмотри отрезок через ▶, нажми «Вставить». Первое место длится 2,5 секунды, скорость должна стать 1,6×. Для 1× можно передвигать исходное выделение целиком.
3. Подставь фото, второй видеоклип и звук. Сохрани, открой заново и проверь переходы, маркеры и экспорт. Добавь ролик обычной кнопкой «+» и убедись, что окно отрезка пропускается.
4. Создай копию своего проекта через «Использовать как шаблон». Отмени выбор файла и проверь исходный проект. Остальные сценарии есть в `tools/export-check/PHONE-CHECKS.md`.

Изменение длительности отрезка относительно прежнего диапазона ячейки заменяет её кривую скорости постоянной подгонкой. Высота звука при этом может измениться. Если Android не может воспроизвести формат в окне обрезки, можно попробовать вставить файл целиком.

## Воспроизведение проверок

Нужны JDK 17, Android SDK 35, зависимости Gradle, FFmpeg и JSON_JAR согласно `tools/export-check/README.md`. Команды выполнялись с заполненным локальным кэшем Gradle.

```sh
./gradlew --offline --max-workers=2 --console=plain assembleDebug :app:lintDebug :app:assembleDebugAndroidTest
MEASURE_PLAYBACK=1 SPLICE_CHECK=1 bash tools/export-check/run.sh
```

Контрольные суммы SHA-256

```text
cef7ada7e2cce823a4eb07844d804db1244c71f969e1c6914764dfe18a8c31d9  TouchSensor-1.65.apk
a8b3c4fe8b10318d7c47edba9d797e63bdc98c73138bf1003221c5a414f37e4b  TouchSensor-1.65-source.zip
98c2e763db8c5407624c4829c6fa449411e5126ce1c6d5025a6ccd155ef0d765  TouchSensor-1.65-Match-Cut.touchsensor.json
```

<details>
<summary>Дополнительная проверка Match Cut на JVM</summary>

Для повторения дополнительной проверки сохрани этот класс как `tools/export-check/motion/MatchCutRender.java`. В `tools/export-check/run.sh` после запуска `EditTimingCheck` добавь следующую команду.

```sh
java -Djava.awt.headless=true -Xmx360m -cp "$out/motion:$out/check:$cp" com.nodeframe.mobile.MatchCutRender
```

```java
package com.nodeframe.mobile;

import static com.nodeframe.mobile.Timeline.*;

import android.content.Context;
import android.media.MediaMetadataRetriever;

import org.json.*;

import java.nio.file.*;

public class MatchCutRender {
    public static void main(String[] args) throws Exception {
        MediaMetadataRetriever.frames = 2700;
        MediaMetadataRetriever.fps = 30;
        MediaMetadataRetriever.w = 96;
        MediaMetadataRetriever.h = 54;
        Timeline t =
                new Timeline(
                        Files.readString(Path.of("../../examples/match-cut.touchsensor.json")));
        TemplateRange range =
                new TemplateRange(TemplateRange.parse("01:04"), TemplateRange.parse("01:08"));
        for (String id : new String[] {"intro", "detail", "outro", "song"}) {
            var c = t.byId(id);
            put(c, "uri", "content://media/fixture/" + id);
            put(c, "kind", id.equals("song") ? "audio" : "video");
            put(c, "templateTrim", true);
            range.apply(c, 30, 2700);
        }
        t = new Timeline(t.data.toString());
        Context ac = new Context();
        var a = new TimelineAudio(ac);
        var sound = t.byId("song");
        put(sound, "uri", "content://media/fixture/" + java.util.UUID.randomUUID());
        var audioFile = a.cacheFile(sound.optString("uri"));
        try {
            try (var stream =
                    new java.io.BufferedOutputStream(Files.newOutputStream(audioFile.toPath()))) {
                for (int i = 0; i < 69 * 44100; i++) {
                    int level =
                            (i / 44100 >= 64 && i / 44100 < 68) ? (i / 44100 - 63) * 1800 : -8500;
                    stream.write(level);
                    stream.write(level >> 8);
                    stream.write(-level);
                    stream.write((-level) >> 8);
                }
            }
            a.load(sound, () -> false);
            var out = a.wave(t, () -> false);
            byte[] wav = Files.readAllBytes(out.toPath());
            Files.delete(out.toPath());
            if (wav.length != 44 + 7 * 44100 * 4) throw new AssertionError("length " + wav.length);
            var buffer = java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            int checks = 0;
            for (int i = 0; i < 210; i++) {
                int pos = i * 1470 + 735;
                int ref = 1800 * (1 + (pos * 4 / (7 * 44100)));
                if (Math.abs(buffer.getShort(44 + pos * 4) - ref) > 1
                        || Math.abs(buffer.getShort(46 + pos * 4) + ref) > 1)
                    throw new AssertionError(
                            "stereo at "
                                    + i
                                    + " got "
                                    + buffer.getShort(44 + pos * 4)
                                    + " vs "
                                    + ref);
                checks++;
            }
            System.out.println(
                    "PASS Match Cut stereo · 308700 stereo samples, "
                            + checks
                            + " checks, 4 sections mapped from 64–68s onto 7s");

            if (t.duration() != 210) throw new AssertionError("length");
            for (int f = 0; f < 210; f++) {
                var c = t.byId(f < 75 ? "intro" : f < 135 ? "detail" : "outro");
                int idx = source(c, f);
                if (idx < 1920 || idx >= 2040) throw new AssertionError("source " + idx);
            }
            TimelineCheck.exportFrames(t, 0);
            java.util.Set<Integer> shades = new java.util.HashSet<>();
            Context app = new Context();
            try (TimelineRenderer r =
                    new TimelineRenderer(app, new TimelineAudio(app), false, () -> false)) {
                for (int f = 0; f < 70; f++) {
                    int shade = r.render(t, f, 96, 54).getPixel(48, 27) & 255;
                    int expected = source(t.byId("intro"), f) % 255;
                    if (Math.abs(shade - expected) > 1)
                        throw new AssertionError(
                                "expected " + expected + " at " + f + " got " + shade);
                    shades.add(shade);
                }
            }
            if (shades.size() < 65) throw new AssertionError("blank");
            System.out.println(
                    "PASS Match Cut · opening range confirmed by changing pixels, "
                            + shades.size()
                            + " distinct shades");
        } finally {
            Files.deleteIfExists(audioFile.toPath());
        }
    }
}
```

</details>

<details>
<summary>Результаты проверок на компьютере</summary>

```text
PASS Export folder: restore, names, recording, rollback, revocation and access ownership
PASS compact layout · 12636 size, density, tab and track combinations, library search
PASS gallery · chronological order, album and media filters, duration, only unavailable slots
PASS template · 15264 samples, 6 frame rates, reverse, synced audio, clips, keys, transitions, beats, Match Cut, node timing
PASS template audio · 66,150 stereo frames match selected samples byte for byte, cancel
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
PASS Match Cut stereo · 308700 stereo samples, 210 checks, 4 sections mapped from 64–68s onto 7s
PASS Timeline · 210/210 Match Cut frames via preview and AdvancedExport
PASS Match Cut · opening range confirmed by changing pixels, 70 distinct shades
```

</details>
