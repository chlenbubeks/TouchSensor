# TouchSensor 1.71.5 · Проверки / Verification

[Релиз / Release](https://github.com/chlenbubeks/TouchSensor/releases/tag/v1.71.5) · [Скиллы / Skills](https://github.com/chlenbubeks/TouchSensor/tree/v1.71.5/skills) · [Сценарии для телефона](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/tools/export-check/PHONE-CHECKS.md)

## Сборка и точность

- Из архива исходников собраны Debug, Performance и тестовый APK. Вариант Performance для Android 7.0+ подписан отладочным ключом. Отладчик Android отключён, меню диагностики работает. Для установки поверх другой сборки должна совпадать подпись.
- 173 проверки на компьютере прошли. Android Lint сообщил о 42 предупреждениях и 0 ошибках. В 700 сравнениях нативной обработки и эталонной Java-реализации совпали все 47 027 900 проверенных пикселей ARGB.
- Проверены возобновление экспорта и стыки сегментов. Для H.264 совпали 241 кадр и 346 пакетов AAC. Для HEVC совпали 193 кадра и 347 пакетов AAC.
- Скиллы проверены отдельно. Парсеры приложения прочитали 9 готовых проектов и 1 сгенерированный таймлайн, затем повторно открыли их после сохранения. Все три манифеста прошли проверку. Три шейдера скомпилированы и слинкованы на Mesa. Проверены обе языковые версии каталога, ошибочные связи, границы склеек и разбор повторяющихся строк отчёта.
- На телефоне и в эмуляторе эта проверка не проводилась. Личные журналы устройств в релиз не входят.

## Замеры / CPU frame timings

Сравнение на одном Linux x86-64 в режиме Auto при 1280 × 720. На каждую сцену и версию пришлось 30 замеров. Числа в миллисекундах относятся к обработке непрозрачного тестового кадра. Чтение видео, экран и кодирование исключены. На втором наборе эффектов медиана улучшилась, но p95 вырос с 139,27 до 145,44 мс. По таблице нельзя определить скорость экспорта MP4 на телефоне.

| Scene | Median 1.71.4 | Median 1.71.5 | p95 1.71.4 | p95 1.71.5 |
| --- | ---: | ---: | ---: | ---: |
| Lens Distort → Cleanup → Sharpen → HSV → Balance → Level → Bloom | 276.19 | 171.56 | 340.70 | 299.74 |
| Motion Blur → Slit Cut → Kick Shake → RGB Split → Flash | 110.95 | 83.95 | 139.27 | 145.44 |
| Blur | 32.90 | 14.74 | 51.34 | 27.42 |
| Prism | 73.08 | 57.45 | 99.31 | 69.18 |
| VHS drift | 186.79 | 117.80 | 292.30 | 180.84 |
| Signal loss | 103.65 | 71.13 | 146.07 | 89.40 |

## Method and scope

The same Linux x86-64 host ran the JVM renderer with Android bitmap and canvas test doubles and native CPU kernels. Each run used five warm-up frames and 15 measured frames per scene. Run order was new, old, old, new. Across six scenes this produced 360 timings. All times are milliseconds. The second stack's median fell while its p95 rose by 6.17 ms. These timings exclude decoding, display and encoding. Use a phone trace for playback and a timed MP4 export for end-to-end comparisons.

The source ZIP built the Debug, Performance and Android test packages. The performance variant uses the local debug certificate with Android debugging disabled. The app's diagnostic UI stays available. All 173 host checks passed. Lint reported 42 warnings and zero errors. The native and Java raster paths matched on 47,027,900 ARGB pixels across 700 renders. Resumed H.264 and HEVC output matched the reference frames and AAC packets. The ten skill project round trips include one generated template. Three plugin manifests passed the app reader and their GLSL programs linked on Mesa. These checks ran on the host without an Android device or emulator.

~~~sh
./gradlew assembleDebug :app:assemblePerformance :app:lintDebug :app:assembleDebugAndroidTest
SPLICE_CHECK=1 bash tools/export-check/run.sh
~~~

[Host test requirements](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/tools/export-check/README.md) · [Frame benchmark](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/ENGINE.md)
