# CLAUDE.md — Claude Code в Android Studio

Этот файл Claude Code читает при старте. Общие правила проекта — в AGENTS.md (подключён ниже), где остановились —
в docs/PROGRESS.md, раздел «▶ Следующий шаг».

@AGENTS.md

## Ты работаешь на компьютере пользователя

- Здесь есть Gradle, Android SDK и adb. Строка AGENTS «ассистент обычно не может собрать Android-проект» к тебе не
  относится: собирай и проверяй сама, до каждого коммита.
- Gradle — из папки `android`: в PowerShell `.\gradlew.bat …`. Перед коммитом кода: тесты затронутых модулей
  (например `:core:playback:test`), перед концом ветки — всё, что делает CI:
  `testDebugUnitTest :core:weather:test :core:lyrics:test :core:ai:test :core:playback:test :core:io:test :core:skins:test lintDebug assembleDebug koverVerifyCoverage`.
- Ноутбук пользователя перегревается: не запускай полную сборку без нужды, начинай с тестов одного модуля.
- Изменил сборку (`*.gradle.kts`, `libs.versions.toml`) — попроси пользователя нажать Sync в Android Studio.
- Телефоны: Samsung SM-S928U (Android 14) и Pixel (Android 17 бета). Установка — `.\gradlew.bat installDebug`
  (телефон по USB, `adb devices`). Журнал приложения пользователь присылает файлом («Журнал» → «Отправить»);
  тот же журнал идёт в logcat с тегами `SMR/<тег>`.
- Покрытие: пороги в `kover { … }` каждого `build.gradle.kts`. После ветки с тестами — `koverLogCoverage` и поднять
  пороги на пункт ниже замера; опускать нельзя.

## Git

- Ветка на каждую задачу от свежего `main`, коммиты делаешь сама, порядок `test:` → `fix:`/`feat:`/`refactor:` →
  `docs: D-xxx`. В конце коммита строка `Co-Authored-By: Claude <noreply@anthropic.com>`.
- `git push`, слияние, `git reset --hard`, удаление веток и файлов — только когда пользователь попросит. Обычно
  push и PR он делает сам: в конце дай команды и ссылку `https://github.com/DT5GEN/LARadio/compare/main...<ветка>`
  с заголовком PR.

## Общение

- По-русски, о себе — в женском роде. Пользователь читает по-английски с трудом: всё объяснять по-русски.
- Крупные шаги без лишних вопросов; спрашивать, только если решение трудно отменить.
- Реплики из переписки с ревьюером и личные замечания пользователя в код, комментарии и коммиты не переносить.
