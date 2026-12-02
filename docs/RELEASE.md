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

## Выпуск версии

```
git tag v0.2.0
git push origin v0.2.0
```
GitHub Actions (вкладка Actions → Release) соберёт подписанный APK, прогонит тесты и прикрепит файл
`SantaMonicaRadio-0.2.0.apk` к странице Releases. `versionName` берётся из тега, `versionCode` — номер запуска.

## Что включено в релизе

- R8: уменьшение и запутывание кода, удаление неиспользуемых ресурсов. Правила для ядра Xray (JNI) и
  сериализуемых классов — `android/app/proguard-rules.pro`. Файл `mapping.txt` сохраняется в артефактах запуска:
  по нему читаются стеки из отчётов о падениях.
- Отладочная сборка (Run в Android Studio) не меняется.

**Проверить после первой релизной сборки:** станции играют, запись, тексты песен и ИИ, маршрутизация через профили
(ядро Xray), погода и стекло. Если что-то падает только в релизе — прислать журнал: скорее всего, R8 убрал класс,
который вызывается по имени, и нужно правило `-keep`.
