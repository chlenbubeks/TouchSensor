# Графы нод

[Подробная инструкция для ИИ](SKILL.md) · [Каталог 163 нод](references/nodes.ru.json)

1. Возьми [градиент с кругом](assets/gradient-composite.touchsensor.json) как основу. В `settings` задай чётные размеры кадра, FPS и длительность. Сохрани ключи формата `TouchSensorProject` версии 2.
2. Найди нужную ноду командой `python3 scripts/nodes.py --ru find COMPOSITE`. Выбор режима хранится индексом с нуля. Для Over подключи передний план к порту 0, фон к порту 1.
3. Для пульсации посмотри [пример LFO](assets/audio-reactive-touchsensor.touchsensor.json). Связи используют ID, выражения используют имена нод. В Transform формула `"bindings":{"0":"1 + Beat.chan1 * 0.15"}` меняет масштаб.
4. Укажи итоговую ноду OUTPUT в `graph.outputId`. Для звука добавь отдельный аудиоисточник и AUDIO_OUT. Сохрани файл с окончанием `.touchsensor.json`.
5. Из этой папки запусти `python3 scripts/nodes.py check assets/gradient-composite.touchsensor.json`, подставив свой путь. Утилита проверяет типы, порты и циклы явных связей. Формулы и итоговое изображение проверь в редакторе.
