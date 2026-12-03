# TouchSensor 0.63

Исходный Android-проект редактора нод TouchSensor. Код написан на Java 17. Приложение поддерживает Android 7.0 и новее.

## Приложение и сборка

1. Распакуй архив и открой папку `TouchSensor-0.63` в Android Studio.
2. Проверь в **SDK Manager**, что установлены **Android SDK Platform 35** и **Android SDK Build-Tools 35.0.0**. Для Gradle выбери JDK 17.
3. Дождись синхронизации Gradle. При первой сборке нужен интернет для загрузки Gradle и зависимостей.
4. Для сборки debug APK открой терминал в папке проекта и выполни команду для своей системы.

   Linux и macOS

   ```sh
   ./gradlew assembleDebug
   ```

   Windows PowerShell

   ```powershell
   .\gradlew.bat assembleDebug
   ```

APK появится в `app/build/outputs/apk/debug/app-debug.apk`. Эмулятор для сборки не нужен. При сборке без Android Studio задай путь к SDK через переменную `ANDROID_HOME`.

## Где что менять

Исходники находятся в `app/src/main/java/com/nodeframe/mobile/`.

| Файлы | Назначение |
| --- | --- |
| `MainActivity.java`, `GraphEditor.java` | Стартовое меню, редактор, таймлайн и параметры нод |
| `GraphDocument.java`, `ProjectStore.java`, `ProjectSettings.java` | Типы нод, связи, формат JSON и сохранение проектов |
| `TopProgram.java`, `TopRaster.java`, `TopGlEffects.java`, `ValueSignals.java` | Вычисление графа, обработка изображений и числовых каналов |
| `VideoPreview.java`, `NodePreviews.java`, `ExportService.java`, `VideoExporter.java` | Предпросмотр и фоновый экспорт |
| `NodePlugin.java`, `PluginStore.java`, `TopShader.java` | Формат плагинов, хранилище и GLSL |
| `app/src/main/res/` | Иконка, темы и строки |
