# TouchSensor 1.41 · Отчёт о проверке

Проверен debug APK версии 1.41, код сборки 141, пакет `com.nodeframe.mobile`. Выполнена чистая сборка из распакованного ZIP. В архиве 221 файл. Содержимое каждого побайтно совпадает с рабочими исходниками. Подпись APK совпадает с версией 1.4.

## Что изменилось

| Сценарий в эмуляторе | 1.4 | 1.41 |
|---|---|---|
| Два разреза внутри появления и исчезновения | На 20 из 30 кадров изменилась прозрачность | На всех 30 кадрах совпала с исходной |
| Шаблон длиной 2 с из проекта 30 FPS в проекте 60 FPS | 60 кадров, 1 с | 120 кадров, 2 с |
| Переход к последнему ключу X от 0 до 1 | Ползунок показывал 0 | Ползунок показывает 1 |

Для второго теста обе версии получили один шаблон с указанным исходным FPS. Новые шаблоны сохраняют эту частоту автоматически. Шаблоны 1.4 без метаданных FPS сохраняют прежнюю длину в кадрах.

## Android 9 · API 28 · x86 · 960 × 540

В эмуляторе открыт встроенный проект Motion Lab из 1.4. После обновления до 1.41 его JSON совпал побайтно. В нём 66 клипов и 12 маркеров. В 1.41 этот проект снова открылся из меню. При перемотке на девятую секунду отобразилась сцена Projected 3D и миниатюры дорожек. Надпись TS 1.4 в самой сцене относится к содержимому старого проекта.

Эмулятор работал на программной эмуляции CPU без KVM. Во время холодного старта команда ожидания запуска достигла тайм-аута. Затем Android зарегистрировал открытие главного экрана через 19,4 с. Интерфейс принимал нажатия. Время запуска на физическом телефоне не измерялось.

Проверены вставка сцены, разрез, отмена, повтор, полноэкранный режим и повторное чтение сохранённого проекта. Все 112 шаблонов графики нарисованы на Android Canvas на кадре 40. Для 24 сцен сверены средние кадры предпросмотра и экспортного рендера размером 160 × 90.

VideoExporter создал два MP4 размером 256 × 256, 30 FPS. MediaExtractor прочитал 12 кадров с ожидаемыми временными метками в каждом файле. Во втором есть дорожка AAC 44,1 кГц. Для звука использован тестовый сигнал 440 Гц в готовом PCM-кэше. Проверялись реверс, разрез, микширование и кодирование. Скорость на телефоне, выбор внешнего файла, работа службы при блокировке экрана, HEVC и физические устройства в этот прогон не входили.

### Тест на 1.4

```text
Split fades, changed frames 20 of 30 (expected 0)
Two-second template at 60 fps, frames 60 (expected 120)
Keyframed slider after seek 0 (expected 1000)
```

### Итоговая сборка 1.41

```text
PASS landscape editor, scene, split, undo, redo, full screen and reload
Split fades, changed frames 0 of 30 (expected 0)
Two-second template at 60 fps, frames 120 (expected 120)
Keyframed slider after seek 1000 (expected 1000)
PASS split, template FPS and inspector synchronization
PASS Android Canvas graphics 112
PASS scene midpoints, preview vs. export renderer 24
PASS AVC 256x256, 30 FPS, 12 timestamps in MP4, silent, bytes 18826
PASS AVC 256x256, 30 FPS, 12 timestamps in MP4, AAC 44100 Hz, bytes 25673
PASS TimelineDeviceCheck all
```

## Проверки на компьютере

Команды повторного запуска находятся в `tools/export-check/README.md` внутри исходного архива. Android Lint выдал 0 ошибок и 34 предупреждения. Число и категории предупреждений совпадают с 1.4. Проверки JVM используют программные замены классов Android.

```text
PASS Export folder: restore, names, recording, rollback, revocation and access ownership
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

## Контрольные суммы SHA-256

```text
9b8b821d47c66a841f540fdb0deba9d7e1a941cd1516bc94f01b025db21e4fd0  TouchSensor-1.41.apk
8d0d6da8e4600e6e666040139c6f9cc7a0ad49be8d359ea7b7efac77866912e3  TouchSensor-1.41-source.zip
```
