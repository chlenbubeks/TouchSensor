# TouchSensor 1.5

Android 7.0+ · Debug APK · versionCode 150

- [Скачать APK / Download APK · 22.8 MB](TouchSensor-1.5.apk?raw=1)
- [Полные исходники / Full source ZIP · 19.5 MB](TouchSensor-1.5-source.zip?raw=1)
- [Chroma Drift · MP4 · 1080 × 1080 · 30 FPS](TouchSensor-1.5-Chroma-Drift.mp4?raw=1)
- [Проект Chroma Drift / Editable JSON project](Chroma-Drift.touchsensor.json?raw=1)
- [SKILL.md · English](TouchSensor-1.5-SKILL.md?raw=1)
- [SKILL.ru.md · Русский](TouchSensor-1.5-SKILL.ru.md?raw=1)
- [Движок / Engine guide · EN](TouchSensor-1.5-ENGINE.md?raw=1)
- [Результаты и проверка на телефоне / Tests and device checklist · RU](TouchSensor-1.5-Tests.md?raw=1)
- [Контрольные суммы / SHA-256](SHA256SUMS.txt?raw=1)

## Русский

Открой **Проекты → Примеры → Chroma Drift**. В этой сцене LFO управляет движением шума, фазой градиента и оттенком. Все элементы можно редактировать. Внешние файлы не нужны.

- Совместимые участки графов Nodes и Timeline обрабатываются через Vulkan. В режиме **Авто** сохраняется 8-битное округление. **Vulkan FP16** сохраняет дробные значения между эффектами. Итоговое видео остаётся 8-битным SDR.
- C++ обрабатывает часть размытий, кривых и 3D LUT. При заполнении квадратного или вертикального кадра сохраняется больше деталей до обрезки.
- Добавлены локальные декодеры FFmpeg для ProRes, DNxHR, FFV1 и других форматов. Timeline сохраняет стерео в предпросмотре и экспорте.
- **Прямой экспорт через GPU** доступен как бета и по умолчанию выключен. Для него нужен совместимый граф Nodes с одним SDR-видео. Условия перечислены в [руководстве](https://github.com/chlenbubeks/TouchSensor/blob/v1.5/ENGINE.md).

Чтобы оценить производительность на своём устройстве, открой **Настройки → Движок рендера → Сравнить CPU и Vulkan**. Сборка и тесты выполнены на Linux. Демо отрисовано через Vulkan SwiftShader и закодировано настольным FFmpeg. Скорость на телефоне и работу Android MediaCodec в 1.5 пока не проверяли.

## English

Open **Projects → Examples → Chroma Drift** to explore an editable graph with LFO-driven noise, palette phase and hue. It needs no external media.

- Compatible Nodes and Timeline effects keep intermediate frames on the GPU. **Auto** preserves 8-bit rounding. **Vulkan FP16** keeps fractional intermediate colors. Final output remains 8-bit SDR.
- Native C++ handles eligible blur, curve and 3D LUT operations. Square and portrait crops retain more source detail.
- Local FFmpeg readers add support for ProRes, DNxHR, FFV1 and other footage. Timeline preserves stereo in preview and export.
- **Direct GPU export** is an opt-in beta for eligible single-video SDR Nodes projects. See [requirements and fallback behavior](https://github.com/chlenbubeks/TouchSensor/blob/v1.5/ENGINE.md).

Use **Settings → Rendering engine → Compare CPU and Vulkan** for timings on your device. The build and tests ran on Linux. Vulkan SwiftShader rendered the demo and desktop FFmpeg encoded it. Phone performance and Android MediaCodec behavior still need device testing.

[TouchSensor · MIT](https://github.com/chlenbubeks/TouchSensor/blob/v1.5/LICENSE) · [FFmpeg 7.1.6 · LGPL 2.1+](https://github.com/chlenbubeks/TouchSensor/blob/v1.5/app/src/main/assets/licenses/NOTICE.txt) · [Native build and relinking](https://github.com/chlenbubeks/TouchSensor/blob/v1.5/ENGINE.md#source-and-licensing)

[Все версии / All versions](https://github.com/chlenbubeks/TouchSensor/blob/main/RELEASES.md) · [v1.5 · Code](https://github.com/chlenbubeks/TouchSensor/tree/v1.5)
