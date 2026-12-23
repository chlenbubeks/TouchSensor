# TouchSensor 1.41

Android 7.0+ · Debug APK · versionCode 141

- [Скачать APK / Download APK · 5.2 MB](TouchSensor-1.41.apk?raw=1)
- [Исходники с руководствами на двух языках / Source ZIP with both guides](TouchSensor-1.41-source-EN.zip?raw=1)
- [Первоначальный ZIP / Original source archive](TouchSensor-1.41-source.zip?raw=1)
- [SKILL.md · English](TouchSensor-1.41-SKILL.md?raw=1)
- [SKILL.ru.md · Русский](TouchSensor-1.41-SKILL.ru.md?raw=1)
- [Отчёт о проверке / Original test report · RU](TouchSensor-1.41-Tests.md?raw=1)
- [Контрольные суммы / SHA-256](SHA256SUMS.txt?raw=1)

## Русский

В этой версии исправлены разрезы, перемотка и перенос графики между проектами с разной частотой кадров. Разрез во время появления или исчезновения сохраняет фазу анимации. Ползунок и курсор кривой следуют за выбранным кадром. Двухсекундный шаблон из проекта 30 FPS занимает 120 кадров при 60 FPS.

В архиве с суффиксом `-EN` есть [английское](https://github.com/chlenbubeks/TouchSensor/blob/v1.41/SKILL.md) и [русское](https://github.com/chlenbubeks/TouchSensor/blob/v1.41/SKILL.ru.md) руководства. Первоначальный архив сохранён для сверки с отчётом. Код приложения одинаков в обоих ZIP.

## English

Splitting a clip now preserves the phase of in and out animations. Seeking updates keyframed sliders and the curve playhead. New graphics retain their source FPS, so a two-second design saved at 30 FPS runs for 120 frames at 60 FPS.

The `-EN` source archive includes both guides. The original ZIP is available for comparison with the test report. Both archives contain the same Android app code.

[Все версии / All versions](https://github.com/chlenbubeks/TouchSensor/blob/main/RELEASES.md) · [v1.41 · Code](https://github.com/chlenbubeks/TouchSensor/tree/v1.41)
