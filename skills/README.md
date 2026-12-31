# TouchSensor 1.71.5 · AI skills

[Скачать все шесть скиллов / Download all six skills](https://github.com/chlenbubeks/TouchSensor/raw/refs/heads/release-files/releases/v1.71.5/TouchSensor-1.71.5-skills.zip) · [Справочник по приложению](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/SKILL.ru.md) · [Complete handbook](https://github.com/chlenbubeks/TouchSensor/blob/v1.71.5/SKILL.md)

## Как пользоваться

Распакуй ZIP и выбери папку из таблицы. Для Codex скопируй нужные папки целиком в `.agents/skills/` проекта или `~/.agents/skills/` для всех проектов. Открой новую сессию и укажи имя скилла через `$`. В чате с загрузкой файлов можно прикрепить нужную папку архивом и попросить ИИ прочитать её `SKILL.md`. Внутри каждой папки есть краткая инструкция на русском. Язык запросов свободный.

| Скилл | Что можно попросить |
| --- | --- |
| [Nodes](touchsensor-nodes/SKILL.ru.md) | `$touchsensor-nodes Собери квадратный проект на 6 секунд с градиентом и пульсирующим кругом. Дай готовый JSON.` |
| [Timeline](touchsensor-timeline/SKILL.ru.md) | `$touchsensor-timeline Сделай шаблон 1080×1920, 30 fps. Склейки на кадрах 15, 45, 60. Конец на 90. Нужна дорожка под музыку.` |
| [Плагины](touchsensor-plugins/SKILL.ru.md) | `$touchsensor-plugins Сделай плавную вертикальную шторку между двумя входами. Хочу менять ширину края.` |
| [Python](touchsensor-python/SKILL.ru.md) | `$touchsensor-python Напиши макрос плавного зума на каждый второй бит выбранного клипа.` |
| [Диагностика](touchsensor-performance/SKILL.ru.md) | `$touchsensor-performance Разбери мой отчёт. Покажи, где декодирование не укладывается в 33 мс, и предложи контрольный замер.` |
| [Android](touchsensor-android/SKILL.ru.md) | `$touchsensor-android Проверь новый TOP на прозрачных границах, собери APK и проверь совместимость старых проектов.` |

## Using the skills

Extract the ZIP. In Codex, copy the desired `touchsensor-*` directories to your project's `.agents/skills/` or your personal `~/.agents/skills/`. Keep each folder intact so the skill can open its examples, references and tools. Start a new session and invoke a skill by name, e.g. `$touchsensor-nodes Build a looping 4-second orbit and give me an editable project.` For other assistants, attach the relevant folder and point to its `SKILL.md`.

| Skill | Practical tools |
| --- | --- |
| [Nodes](touchsensor-nodes/SKILL.md) | Search 163 types in English or Russian and check explicit project wires. |
| [Timeline](touchsensor-timeline/SKILL.md) | Generate replaceable image or video slots from frame boundaries with optional beat markers and audio. |
| [GLSL plugins](touchsensor-plugins/SKILL.md) | Start with a generator, tint or two-input wipe. |
| [MicroPython](touchsensor-python/SKILL.md) | Adapt 12 templates and two runnable projects. |
| [Performance](touchsensor-performance/SKILL.md) | Parse benchmark and Debug menu reports locally. Try synthetic logs before using private data. |
| [Android](touchsensor-android/SKILL.md) | Follow the source map, validate JSON with the app readers and test a change. |

The `scripts/` Python utilities use the Python 3.9+ standard library on a computer. Run files under `touchsensor-python/assets/templates/` inside TouchSensor. Import `.touchsensor.json` from Projects and `.plugin.json` from Plugins. Review any script before executing it.
