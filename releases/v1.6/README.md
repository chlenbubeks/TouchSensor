# TouchSensor 1.6 · North Ridge

Android 7.0+ · Debug APK · versionCode 160 · `com.nodeframe.mobile`

**[Скачать APK / Download APK · 26.7 MB](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6.apk)** · **[Исходники / Source ZIP · 24.1 MB](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-source.zip)** · [SHA-256](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/SHA256SUMS.txt)

[Руководство](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/docs/Guide-1.6.ru.md) · [English guide](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/docs/Guide-1.6.en.md) · [North Ridge · MP4](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-North-Ridge.mp4) · [6 проектов / 6 projects](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-Examples.zip) · [Offline HTML · RU + EN](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-Guide.html)

## Русский

Открой **Проекты → Примеры → North Ridge · Timeline**. Поменяй значения в [таблице высот](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/docs/north-ridge.csv) и загрузи её в ноду `Ascent`. График поверх видео покажет твой маршрут. В **First Light** можно изменить саму 3D-сцену, а из **Ridge Line** экспортировать график на прозрачном фоне.

- **Ноды.** В каталоге 161 тип нод. Семь новых — XY Pad, Table, Data View, Gyroscope, Audio Band, GLB и Field. Запиши движение пальца, перезапиши один такт и коснись провода для просмотра сигнала или альфа-канала.
- **Монтаж.** Совмещай исходные кадры с долями на кривой скорости. Связывай движение слоёв и применяй общий граф к нескольким клипам с разной силой. Добавлены трекинг плоскости, стабилизация, деформация по сетке, размытие в движении, анимация букв и микшер с приглушением музыки под голос.
- **Файлы и экспорт.** Упакуй проект вместе с медиа, LUT и плагинами. Для MP4 доступны продолжение с последнего готового сегмента и очередь с отдельным кадрированием для 9:16, 1:1 и 16:9. Для прозрачной графики выбери последовательность PNG.

Сохранение HDR требует совместимого исходника BT.2020 PQ или HLG, Android 13+ и оборудования с поддержкой редактирования HEVC Main 10. Есть [ограничения на монтаж и эффекты](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/docs/Guide-1.6.ru.md#что-важно-перед-экспортом).

Подпись APK совпадает с версией 1.5 из этого репозитория. Сохрани копии важных проектов перед обновлением. Сборка и проверки выполнены на Linux. Проверка на телефоне ещё нужна.

## English

Open **Projects → Examples → North Ridge · Timeline**. Edit the [elevation table](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/docs/north-ridge.csv) and load it into `Ascent` to plot your own route over the video. Open **First Light** to change the 3D scene, or export the **Ridge Line** overlay on a transparent background.

- **Nodes.** Seven additions bring the catalog to 161 node types. Try XY Pad, Table, Data View, Gyroscope, Audio Band, GLB and Field. Record a gesture, replace one bar and tap a wire to inspect signal history or alpha.
- **Timeline.** Align source frames with a beat on a speed curve. Parent layers and share effect graphs while keeping separate strengths. Use planar tracking, stabilization, mesh warps, motion blur, per-letter animation and a group mixer with voice ducking.
- **Files and export.** Pack a project with its media, LUTs and plugins. Resume MP4 from the last complete segment, queue separate crops for 9:16, 1:1 and 16:9, or render transparent PNG sequences.

Preserving HDR needs compatible BT.2020 PQ or HLG footage, Android 13+ and HEVC Main 10 HDR editing hardware. See [supported edits and effects](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/docs/Guide-1.6.en.md#before-exporting).

The APK uses the same signing certificate as the 1.5 build in this repository. Back up important projects before updating. Builds and tests ran on Linux. On-device verification is still pending.

## Материалы / Resources

- [SKILL.md · English](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-SKILL.md)
- [SKILL.ru.md · Русский](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-SKILL.ru.md)
- [Отчёт о проверке / Test report · RU](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-Tests.md)
- [Проверка на телефоне / Device checklist · RU](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-Phone-checks.md)
- [Для разработчиков / Developer QA kit · Android test APK and logs](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.6/TouchSensor-1.6-QA.zip)

[Исходный код / Source tree](https://github.com/chlenbubeks/TouchSensor/tree/v1.6) · [Все версии / All versions](https://github.com/chlenbubeks/TouchSensor/blob/main/RELEASES.md) · [MIT](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/LICENSE) · [FFmpeg 7.1.6 · LGPL 2.1+](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/app/src/main/assets/licenses/NOTICE.txt) · [Native build and relinking](https://github.com/chlenbubeks/TouchSensor/blob/v1.6/ENGINE.md#source-and-licensing)
