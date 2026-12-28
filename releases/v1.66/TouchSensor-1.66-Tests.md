# TouchSensor 1.66 · Проверка ритма и монтажа

## Что изменилось

В Cut Edit и Timeline по умолчанию работает режим «Ритм». Он читает стереозвук выбранного отрезка и отслеживает изменения спектра по 16 частотным полосам. По повторению ударов он оценивает локальный темп и положение долей. В паузах доли по сетке не добавляются. Режим «Акценты» сохраняет больше отдельных ударов. Режим «Быстро» использует прежний кэш уровней трёх полос. Алгоритм работает на устройстве без обученной нейросети.

## Результаты

| Проверка | Результат |
|---|---|
| Встроенный Pulse Cut, WAV, 30 кадров/с | 16 из 16 на ожидаемом кадре, 120 BPM. По 8 ударов в режимах баса и высоких частот |
| Этот же тест после кодирования в AAC, MP3 и Opus | По 16 из 16 на ожидаемом кадре в каждом из 12 файлов. Для 64, 96, 128 и 192 кбит/с также проверены оба фильтра. По 8 из 8, без лишних меток |
| 6 синтетических смесей со слабыми ударами на фоне длительных тонов и шума | 206 из 206 без лишних меток. Допуск ±2 кадра при 120 кадрах/с (16,7 мс). Темп от 72 до 174 BPM, включая переход со 120 до 150 BPM |
| 3 минуты тестовых импульсов со случайным небольшим отклонением времени и плавным ускорением со 108 до 144 BPM | 378 из 378 на ожидаемом кадре при 60 кадрах/с. Отдельная проверка на JVM с размером кучи до 64 МиБ |
| Тишина, постоянный тон, белый шум | В тишине меток нет. На тоне и шуме по одной метке в кадре 0, регулярной пульсации нет |
| Основные и промежуточные удары | «Ритм» нашёл 16 основных, «Акценты» — 32 с промежуточными |
| Слабый звук перед ударом после сжатия | Отдельно проверены 15 атак на границе кадра в обоих режимах |
| Привязка к клипу | Противофаза каналов, реверс, обрезка, 2×, сброс скорости, пауза в 4 секунды, отмена сканирования |
| Ручная разметка | Математика времени касания, смещения и отмены, перемещение, повторный анализ, сохранение и загрузка JSON при 24, 25, 30, 60, 120 и 240 кадрах/с |

В первой проверке MP3 обнаружилось раннее срабатывание из-за слабого предэха. Порог уточнён по уровню основной атаки. Чтобы отделить низкие удары от сжатых звуков среднего диапазона, детектор также проверяет долю энергии в низких частотах сразу после атаки.

Это контролируемые тестовые сигналы. Доля найденных ударов на произвольной музыке неизвестна. Кодирование и обратное декодирование тестов со сжатием выполнены FFmpeg на компьютере. Оценивался детектор, получивший PCM 44,1 кГц. Android MediaCodec, физические касания, динамик, Bluetooth и экран устройства не проверялись. Эмулятор не запускался.

## Сборка и проверки

- Debug APK собран из распакованного архива 1.66, пакет com.nodeframe.mobile, versionCode 166. Минимальная версия Android 7.0, целевой API 35. Состав разрешений совпадает с 1.65.
- Проверены все 432 файла в исходном архиве, 22 примера приложения, выравнивание APK и 12 нативных библиотек для четырёх архитектур. Подпись APK совпадает с 1.65.
- Android Lint — 0 errors, 39 warnings. Также собран тестовый APK без установки на устройство.
- В журнале проверок на компьютере 136 строк PASS. Это группы проверок с разным числом сценариев. В тестах интерфейсных зависимостей используются заглушки Android и Java2D. Сборка частей MP4 проверялась на реальных пакетах H.264, HEVC и AAC.
- Основной тест детектора расположен в `tools/export-check/BeatTrackerCheck.java`, проверка встроенного примера в `tools/export-check/motion/PulseCut.java`. Варианты с разным битрейтом и трёхминутный прогон проверены отдельно. Список ручных проверок находится в `tools/export-check/PHONE-CHECKS.md`.

```sh
./gradlew --offline --max-workers=2 --console=plain assembleDebug :app:lintDebug :app:assembleDebugAndroidTest
SPLICE_CHECK=1 bash tools/export-check/run.sh
```

Для запуска нужны Android SDK 35, JDK, установленные зависимости Gradle, переменные ANDROID_HOME и JSON_JAR из инструкции проекта. Для проверки склейки нужны FFmpeg и Python. При тесте импорта проекта среда первоначально исчерпала доступное место. Для повторной проверки временные файлы JVM перенесены на отдельный диск с запасом места. Защита приложения от нехватки места осталась включена. При первом запуске с пустым кэшем убери флаг `--offline`.

## SHA-256

```text
73c1042bfdddeebf032d36b3667671dca58a9077fbb2ba4732968b9584d90823  TouchSensor-1.66.apk
1d9d40bccca837a2eca7e951a9ab2bcb4b692027bdabb446c43f0784fa596044  TouchSensor-1.66-source.zip
cfd3c3a9eb46542c143b2d062914c4724bc92fd66123dde9606a7069dd486f3e  Сертификат APK
```

## Измерения

```text
Mixture 120→120 · pulse 24/24, extra 0, quick 0/24, extra 1
Mixture 72→72 · pulse 19/19, extra 0, quick 0/19, extra 1
Mixture 97→97 · pulse 26/26, extra 0, quick 2/26, extra 1
Mixture 139→139 · pulse 37/37, extra 0, quick 4/37, extra 1
Mixture 174→174 · pulse 46/46, extra 0, quick 3/46, extra 1
Mixture 120→150 · pulse 54/54, extra 0, quick 0/54, extra 1
180 s / 60 fps / 108-144 BPM • 378 expected, 378 detected, 378 exact, 378 within 1 frame, 0 extra

pulse-128.m4a.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-128.m4a.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-128.m4a.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-128.mp3.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-128.mp3.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-128.mp3.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-128.ogg.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-128.ogg.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-128.ogg.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-192.m4a.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-192.m4a.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-192.m4a.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-192.mp3.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-192.mp3.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-192.mp3.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-192.ogg.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-192.ogg.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-192.ogg.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-64.m4a.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-64.m4a.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-64.m4a.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-64.mp3.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-64.mp3.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-64.mp3.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-64.ogg.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-64.ogg.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-64.ogg.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-96.m4a.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-96.m4a.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-96.m4a.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-96.mp3.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-96.mp3.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-96.mp3.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-96.ogg.pcm FULL : 16/16 ±1, 16 exact, 0 extra, 120 BPM
pulse-96.ogg.pcm BASS : 8/8 ±1, 8 exact, 0 extra, 120 BPM
pulse-96.ogg.pcm HIGH : 8/8 ±1, 8 exact, 0 extra, 120 BPM
```

## Успешные проверки из журнала JVM

```text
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
PASS Pulse Cut spectral tracker · 120 BPM, 16/16 beats, 8 bass, 8 high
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
```

<details>
<summary>Скрипт для повторения дополнительных проверок со сжатием и плавным ускорением</summary>

Сохрани блок ниже в файл `audio-check.sh`. Запусти `bash audio-check.sh` из папки с `gradlew` после основной сборки. Требуется FFmpeg с кодировщиками AAC, libmp3lame и libopus. Скрипт проверяет декодированный тестовый сигнал из примера Pulse Cut и временно создаёт ещё один сигнал с известными моментами импульсов. Он работает в отдельной временной папке.

```bash
# Run at the project root with the same SDK, JSON_JAR and Gradle cache as the host suite.
set -euo pipefail
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp=$(./gradlew --offline -q -I tools/export-check/test-classpath.gradle :app:exportTestClasspath | sed -n 's/^EXPORT_CP=//p')
test -n "$cp"
cp="$JSON_JAR:$ANDROID_HOME/platforms/android-35/android.jar:$cp"
unzip -p examples/pulse-cut.touchsensor.zip media/00001.bin > "$work/test.wav"
for rate in 64 96 128 192
do
    for codec in aac:m4a libmp3lame:mp3 libopus:ogg
    do
        name="$work/pulse-$rate.${codec#*:}"
        ffmpeg -loglevel error -i "$work/test.wav" -c:a "${codec%:*}" -b:a "${rate}k" "$name"
        ffmpeg -loglevel error -i "$name" -ar 44100 -ac 2 -f s16le "$name.pcm"
    done
done
cat > "$work/BeatFiles.java" <<'JAVA'
package com.nodeframe.mobile;

import java.io.File;
import java.util.ArrayList;

public final class BeatFiles {
    public static void main(String[] args) throws Exception {
        for (String filename : args) {
            var file = new File(filename);
            var sound = new TimelineAudio.Sound(file, () -> false);
            var project = new Timeline("Files", 640, 360, 30);
            var clip = project.add("audio", "Sound", "content://test/audio", -1, 0, 240);
            for (CutBeats.Band band : CutBeats.Band.values()) {
                var result = BeatAnalysis.analyze(sound, clip, 30, band, 50, 180,
                        BeatAnalysis.Mode.PULSE, () -> false, n -> {});
                var expected = new ArrayList<Integer>();
                for (int k = 0; k < 16; k++) {
                    if (band == CutBeats.Band.FULL || (band == CutBeats.Band.BASS) == (k % 2 == 0))
                        expected.add(k * 15);
                }
                System.out.println(file.getName() + " " + band + " " + result);
                if (!expected.equals(result.frames()) || result.bpm() != 120)
                    throw new AssertionError("Expected " + expected + " at 120 BPM");
            }
        }
    }
}
JAVA
cat > "$work/DurationProbe.java" <<'JAVA'
package com.nodeframe.mobile;
import static com.nodeframe.mobile.TimelineAudio.*;
import java.io.*;
import java.util.*;
import java.nio.*;
import java.nio.file.*;
public final class DurationProbe {
    public static void main(String[] args) throws Exception {
        int fps = 60, seconds = 180;
        File file = new File("drift-temp.pcm");
        Random random = new Random(22);
        List<Integer> expected = new ArrayList<>();
        try {
            try (BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(file))) {
                double next = .23, last = -1;
                for (int i = 0; i < RATE * seconds; i++) {
                    double time = (double)i / RATE;
                    if (time >= next) {
                        if (time < seconds - .1) expected.add(i * fps / RATE);
                        last = time;
                        next += 60 / (108. + 36. * time / seconds) + .005 * (random.nextDouble() - .5);
                    }
                    double elapsed = time - last;
                    int value = (int) (120 * (random.nextDouble() - .5));
                    if (elapsed < .09 && last < seconds - .1) {
                        value += (int)(10000 * Math.exp(-elapsed*44) * Math.cos(79 * Math.PI * 2 * elapsed));
                    }
                    out.write(value);out.write(value>>8);out.write(-value);out.write((-value)>>8);
                }
            }
            Timeline t=new Timeline("Stress",640,360,fps);
            var clip=t.add("audio","Sound","content://test/audio",-1,0,seconds*fps);
            var sound=new TimelineAudio.Sound(file,()->false);
            var result=BeatAnalysis.analyze(sound,clip,fps,CutBeats.Band.FULL,50,180,BeatAnalysis.Mode.PULSE,()->false,n->{});
            List<Integer> got=result.frames();
            int exact=0, close=0;
            for(int i:expected) {
                if (got.contains(i)) exact++;
                if (got.stream().anyMatch(v -> Math.abs(v-i)<=1)) close++;
            }
            System.out.printf("180 s / 60 fps / 108-144 BPM • %d expected, %d detected, %d exact, %d within 1 frame, %d extra%n",expected.size(),got.size(),exact,close,got.size()-close);
        } finally {
            Files.deleteIfExists(file.toPath());
        }
    }
}
JAVA
javac -cp "$cp" -d "$work" $(find tools/export-check/stubs tools/export-check/decode -name '*.java') "$work/"*.java
(
    cd "$work"
    java -cp ".:$cp" com.nodeframe.mobile.BeatFiles pulse-*.pcm
    java -Xmx64m -cp ".:$cp" com.nodeframe.mobile.DurationProbe
)
```

</details>
