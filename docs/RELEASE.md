# Релизная сборка

## Один раз: ключ подписи

Ключ подписи — это «паспорт» приложения: обновление ставится поверх старой версии, только если подписано тем же
ключом. **Потерять его нельзя, выкладывать в git нельзя.** Храните файл и пароли в менеджере паролей.

1. В PowerShell из папки `android` (keytool входит в JDK, который ставит Android Studio):
   ```
   keytool -genkeypair -v -keystore release.jks -alias smradio -keyalg RSA -keysize 4096 -validity 10000
   ```
   Программа спросит пароль и имя — запомните пароль.
2. Рядом создайте файл `android/keystore.properties` (он в `.gitignore`):
   ```
   storeFile=release.jks
   storePassword=ваш_пароль
   keyAlias=smradio
   keyPassword=ваш_пароль
   ```
3. Для GitHub (сборка по тегу): Settings → Secrets and variables → Actions → New repository secret:
   - `SMR_KEYSTORE_BASE64` — содержимое ключа в base64: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard` (PowerShell, из папки `android`), затем вставить;
   - `SMR_KEYSTORE_PASSWORD`, `SMR_KEY_ALIAS` (`smradio`), `SMR_KEY_PASSWORD`.

## Локально

`cd android && ./gradlew assembleRelease` → `android/app/build/outputs/apk/release/app-release.apk`.
Без `keystore.properties` APK собирается неподписанным (на телефон такой не ставится).

Чтобы поставить такой APK поверх выпущенной версии, `versionCode` должен быть не меньше установленного:
`.\gradlew.bat assembleRelease "-PversionName=0.3.1" "-PversionCode=5"`, затем `adb install -r …\app-release.apk`.

## Выпуск версии

1. До тега: описание по-русски в `docs/releases/v0.3.0.md` (имя файла — как у тега) уже в `main`, релизный APK проверен
   на телефоне.
2. По желанию — проба без публикации: Actions → Release → Run workflow. Сборка пройдёт тем же путём, проверит секреты и
   подпись, APK останется в артефактах запуска.
3. Тег от свежего `main`:
   ```
   git tag v0.3.0
   git push origin v0.3.0
   ```

GitHub Actions (вкладка Actions → Release) прогонит тесты, соберёт подписанный APK, сверит отпечаток ключа и прикрепит
файл `SantaMonicaRadio-0.3.0.apk` к странице Releases. `versionName` берётся из тега, `versionCode` — номер запуска.
Версии `v0.*` отмечаются как pre-release сами. Сборка останавливается, если нет секретов, нет файла описания или APK
подписан другим ключом (отпечаток — `CERT_SHA256` в `release.yml`; он открытый и меняется только вместе с ключом).

## Отладочная версия рядом

Debug-сборка — отдельное приложение `app.smradio.dev` («SMR DEV», янтарная иконка) со своими данными. Она не заменяет
выпущенную версию и не видит её записей и настроек.
## Что включено в релизе

- R8: уменьшение и запутывание кода, удаление неиспользуемых ресурсов. Правила для сетевого ядра (JNI) и
  сериализуемых классов — `android/app/proguard-rules.pro`. Файл `mapping.txt` сохраняется в артефактах запуска:
  по нему читаются стеки из отчётов о падениях.
- Отладочная сборка (Run в Android Studio) не сжимается.

**Проверить после первой релизной сборки:** станции играют, запись, тексты песен и ИИ, запись по расписанию, сетевое ядро, погода и стекло. Если что-то падает только в релизе — прислать журнал: скорее всего, R8 убрал класс,
который вызывается по имени, и нужно правило `-keep`.
