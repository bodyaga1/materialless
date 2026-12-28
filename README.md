<div align="center">

<img src="TMessagesProj/src/main/res/mipmap-xxxhdpi/ic_launcher_materialless_light_round.png" width="120" alt="materialless light">

# materialless

Telegram для Android с оформлением Material, настраиваемой навигацией и плагинами exteraless.

[Скачать APK](https://github.com/bodyaga1/materialless/releases) · [Сообщить об ошибке](https://github.com/bodyaga1/materialless/issues) · [Telegram](https://t.me/oppochatt)

[English](#english)

</div>

## О проекте

materialless — форк [exteraless](https://github.com/exteraless/exteraless), основанного на
[NagramX](https://github.com/risin42/NagramX). Изменения этого форка сосредоточены на интерфейсе:
карточках настроек, навигации, шапке чатов, поле ввода и анимациях.

Проект развивается. Совместимость отдельных плагинов и работа новых элементов интерфейса
могут отличаться между устройствами.

| Параметр | Значение |
| --- | --- |
| Android | 7.0 и новее, `minSdk 24` |
| Архитектуры | `arm64-v8a`, `x86_64` |
| Имя пакета | `com.materialless.app` |
| Python для плагинов | 3.11, модифицированный runtime Chaquopy |

## Возможности

- Оформление Material 3 и Monet, круглые кнопки шапки и подложки поля ввода.
- Плавающая панель навигации: порядок кнопок, подписи, размеры, формы и цвета.
- Стиль Material 3 Expressive для настроек: профиль, плитки разделов и строка обновлений.
- Единый раздел materialless: оформление, чаты, уведомления, приватность и история,
  плагины и общие параметры клиента.
- Настройка списка: группировка, разделители, порядок пунктов и скрытие отдельных разделов.
- Анимации сообщений и текста, быстрый выбор стикеров, уведомления внутри приложения.
- Плагины exteraless: `.plugin`, `.elyx`, `.eaf`, журнал активности, разрешения,
  импорт и экспорт, отключение плагинов после повторных сбоев.
- Плеер Material 3 с очередью и текстами песен, режим призрака, сохранение удалённых
  сообщений и истории правок — возможности унаследованы от основы.
- Проверка обновлений через GitHub, выбор частоты проверки и заметки по версиям.

Часть функций включается отдельно: **Настройки → Настройки materialless**.
Настройки exteraless и AyuGram находятся внутри этого раздела и сгруппированы по назначению.
Чтобы вернуться к оформлению exteraless, отключите **Оформление и навигация → Редизайны materialless**.
В том же разделе можно отдельно отключить **Material 3 Expressive** для компактного экрана настроек
или включить **Объединять кнопки шапки**, чтобы поместить соседние кнопки на общую подложку.
Разрешения плагинов помогают контролировать доступ, но не заменяют проверку доверия к их авторам.

## Установка и обновление

Скачайте APK в [Releases](https://github.com/bodyaga1/materialless/releases).
В разделе **Assets** последнего Stable-релиза (`vX.Y.Z`) выберите файл `materialless-v…apk`.
Если вы намеренно хотите предварительную версию, выберите Beta-релиз.
Архивы **Source code** содержат исходный код приложения.
Для большинства телефонов подходит `arm64-v8a`; универсальный APK содержит обе архитектуры.

Обновление поверх установленной версии требует того же имени пакета и ключа подписи.
APK, собранный со своим ключом, не заменит установленную сборку с другой подписью.

Изменения версий: [на русском](TMessagesProj/src/main/assets/changelog/ru.md)
и [на английском](TMessagesProj/src/main/assets/changelog/en.md).

## Сборка

Нужны JDK 21, Python 3.11 и Android SDK. Версии инструментов заданы в Gradle:
SDK 37, Build Tools 36.0.0, NDK 27.2.12479018 и CMake 3.31.6 или новее.
Нативная сборка также запускает Bash-скрипты; для неё используйте Linux или WSL.
В Windows размещайте проект в каталоге без кириллицы, например `C:/src/materialless`.

### 1. Исходники и подмодули

```bash
git clone --recursive --shallow-submodules https://github.com/bodyaga1/materialless.git
cd materialless
```

Если копия уже есть:

```bash
git submodule update --init --recursive --depth=1
```

Подмодули нужны для native-библиотек, медиаплеера и модифицированного Python runtime.

### 2. Локальная конфигурация

Получите `TELEGRAM_APP_ID` и `TELEGRAM_APP_HASH` на [my.telegram.org](https://my.telegram.org/auth).
Создайте `local.properties` в корне:

```properties
sdk.dir=/path/to/Android/Sdk
TELEGRAM_APP_ID=your_app_id
TELEGRAM_APP_HASH=your_app_hash
CHAQUOPY_BUILD_PYTHON=/path/to/python3.11
```

В Windows используйте прямые слеши в путях, например `C:/Python311/python.exe`.
`CHAQUOPY_BUILD_PYTHON` можно задать и переменной окружения.
`local.properties` не входит в Git.

Для своего Firebase-проекта замените `TMessagesProj/google-services.json` конфигурацией
для пакета `com.materialless.app`. При необходимости задайте `MAPS_API_KEY` и `GLYPH_API_KEY`
в `local.properties` или переменных окружения.

### 3. APK

Пример сборки для ARM64:

```bash
NATIVE_TARGET=arm64-v8a ./gradlew :TMessagesProj:assembleDebug
```

Готовые файлы: `TMessagesProj/build/outputs/apk/debug/`.
Для release используйте `:TMessagesProj:assembleRelease`; результат находится в `outputs/apk/release/`.

| `NATIVE_TARGET` | Результат |
| --- | --- |
| `arm64-v8a` | APK для ARM64 |
| `x86_64` | APK для x86-64 |
| `universal` или пустое значение | Один APK с обеими архитектурами |
| `SKIP` | Проверка Java/Kotlin без native-задач; не готовая сборка клиента |

Для проверки компиляции в PowerShell:

```powershell
$env:NATIVE_TARGET = 'SKIP'
$env:CHAQUOPY_BUILD_PYTHON = 'C:/Python311/python.exe'
.\gradlew.bat :TMessagesProj:compileDebugJavaWithJavac --console=plain
```

### Подпись

Для собственной подписи положите ключ в `TMessagesProj/release.keystore` и добавьте:

```properties
KEYSTORE_PASS=your_store_password
ALIAS_NAME=your_key_alias
ALIAS_PASS=your_key_password
```

Без настроенного ключа Gradle использует отладочную подпись Android.
Не добавляйте ключи и пароли в репозиторий.

### GitHub Actions

Workflow [Release Build](.github/workflows/release.yml) собирает универсальный APK.
Его можно запустить вручную; выключите `publish`, если нужен только артефакт сборки.
Публикация Stable запускается вручную с `beta=false` или тегом `vX.Y.Z`;
версия тега должна совпадать с версией приложения. Пуш в ветку `beta` или ручной
запуск с `beta=true` создаёт предварительный релиз `X.Y.Z-beta.N`.

**Восстановление прерванной публикации.** Workflow публикует только проверенный
APK и два файла ревизий (`revisions-en.md`, `revisions-ru.md`) с совпадающими
именами, размерами и SHA-256. Повторный запуск сборки даже для того же коммита
может создать другие байты APK (в том числе из-за метки времени сборки);
повторная публикация такого файла поверх прежнего черновика намеренно запрещена.
Если публикация прервалась, проверьте, что релиз всё ещё является черновиком,
его тег и целевой коммит совпадают с проверенной сборкой, а содержимое Assets
известно вам. В случае лишних, неполных или несовпадающих файлов удалите вручную
только подтверждённые устаревшие файлы этого черновика (или очистите все три
файла черновика, если пересобираете их вместе). Затем заново запустите полный
workflow на проверенном коммите с тем же каналом и версией. Не удаляйте тег или
уже опубликованный релиз; если статус или целевой коммит изменился, остановитесь
и разберите состояние вручную. Workflow не удаляет и не заменяет файлы
автоматически при несовпадении и не публикует непроверенный набор.

Для своей подписи задайте секреты репозитория:

- `LOCAL_PROPERTIES` — содержимое `local.properties` в base64.
- `RELEASE_KEYSTORE` — файл ключа в base64.

После успешной новой публикации Stable или Beta в Telegram отправляются баннер
с изменениями и проверенный APK отдельным тихим сообщением. Отправка выполняется
только при наличии `TG_BOT_TOKEN`, `TG_API_ID`, `TG_API_HASH` и `TG_CHAT_ID`; они не
нужны для получения артефакта в Actions. Шаблон, шрифты, маршрутизация по каналам и
темам, офлайн-проверка и восстановление описаны в [инструкции release_poster](Tools/release_poster/README.md).
`[skip telegram]` оставляет опубликованный релиз доступным через GitHub/OTA без рассылки.

## Тесты

Регрессионные проверки обновлятора и элементов интерфейса требуют Python и JDK, без Android-устройства:

```bash
python3 -m unittest discover -s tests -p test_materialless_updater.py -v
```

Остальные проверки запускаются через pytest:

```bash
python3 -m pip install pytest PyYAML
python3 -m pytest tests/ -q
```

Часть тестов требует отдельного корпуса плагинов или артефактов R8.
Условия и пути описаны в [tests/README.md](tests/README.md).

## Сообщить об ошибке

Создайте [issue](https://github.com/bodyaga1/materialless/issues) и укажите версию и код сборки,
модель устройства, версию Android, шаги воспроизведения и ожидаемое поведение.
Для визуального бага приложите скриншот или короткое видео; для падения — журнал, если он доступен.
Перед публикацией уберите личные сообщения и другие приватные данные.

<a id="credits"></a>

## Авторы и лицензия

Авторы унаследованных элементов оформления exteraGram — [@the8055u](https://t.me/the8055u)
и студия [@BlueprintDsgn](https://t.me/BlueprintDsgn). Права на эти материалы принадлежат авторам.

### Лицензии встроенных иконок

Обновлённые встроенные иконки преобразованы из SVG в Android VectorDrawable.
Исходники перечислены в [манифесте генератора](Tools/icon_packs_manifest.json).

- Solar Icon Set от 480 Design распространяется по [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). [Исходники](https://github.com/480-Design/Solar-Icon-Set)
  Дополнительные значки в стиле Solar доступны на условиях CC BY 4.0. [Исходники значков](Tools/icons_custom)
- Remix Icon от Remix-Design распространяется по [Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0). [Исходники](https://github.com/Remix-Design/RemixIcon)
- Material Icons и Symbols распространяются по Apache 2.0. [Исходники](https://github.com/google/material-design-icons)
- Simple Icons распространяются по CC0 1.0. [Исходники](https://github.com/simple-icons/simple-icons)

Проект использует работу [Telegram](https://github.com/DrKLO/Telegram),
[exteraless](https://github.com/exteraless/exteraless), [NagramX](https://github.com/risin42/NagramX),
[Nagram](https://github.com/NextAlone/Nagram), [Nekogram](https://github.com/Nekogram/Nekogram),
[AyuGram](https://github.com/AyuGram/AyuGram4A), [exteraGram](https://github.com/exteraSquad/exteraGram),
[Cherrygram](https://github.com/arsLan4k1390/Cherrygram), [Inugram](https://github.com/teidesu/inugram),
[OctoGram](https://github.com/OctoGramApp/OctoGram) и
[NotSoAndroidAyuGram](https://github.com/Dr4iv3rNope/NotSoAndroidAyuGram).

Исправление потери черновика при цитировании основано на [патче Inugram](https://github.com/teidesu/inugram/blob/4a379d80cb78e65a090f17e041c540ffe8161b06/patches/bugfix/cross-chat-reply-draft-loss.patch), [лицензия MIT](licenses/Inugram-MIT.txt).
Сохранение поиска при выборе участников также адаптировано из [патча Inugram](https://github.com/teidesu/inugram/blob/4a379d80cb78e65a090f17e041c540ffe8161b06/patches/feature/keep-search-peer-select.patch) (MIT).

Лицензия репозитория — [GNU GPL v3](LICENSE). Для сторонних компонентов действуют их лицензии.

## English

**materialless** is a Telegram client for Android, forked from
[exteraless](https://github.com/exteraless/exteraless) and NagramX. It adds Material styling,
configurable navigation, an Expressive settings screen, composer panels and message animations.
It also includes exteraless plugins, its music player and other inherited features.

- Android 7.0+, `arm64-v8a` and `x86_64`.
- Package: `com.materialless.app`.
- [Downloads](https://github.com/bodyaga1/materialless/releases),
  [release notes](TMessagesProj/src/main/assets/changelog/en.md),
  [issues](https://github.com/bodyaga1/materialless/issues).
- Some features are optional: open **Settings → materialless settings**.
- All client options, including inherited exteraless and AyuGram features, are grouped there by purpose.
  Turn off **Appearance and navigation → Materialless redesigns** to return to the exteraless appearance.
  In the same section, turn off **Material 3 Expressive** for a compact settings screen
  or turn on **Group header buttons** to give adjacent header buttons a shared background.

For installation, open [Releases](https://github.com/bodyaga1/materialless/releases) and choose
`materialless-v…apk` under **Assets** in the latest Stable release (`vX.Y.Z`), or a Beta pre-release if you deliberately want that channel.

Build with JDK 21, Python 3.11 and the Android SDK versions listed above.
Clone `https://github.com/bodyaga1/materialless.git` with recursive submodules.
Put your Telegram API credentials, SDK path and Python interpreter path in `local.properties`.
Use Linux or WSL for the Bash-based native build:

```bash
NATIVE_TARGET=arm64-v8a ./gradlew :TMessagesProj:assembleDebug
```

Set `NATIVE_TARGET=universal` for both ABIs. `SKIP` is intended for Java/Kotlin compilation checks.

Local APKs are written to `TMessagesProj/build/outputs/apk/`.
For your own signing key, configure `KEYSTORE_PASS`, `ALIAS_NAME` and `ALIAS_PASS` and place the
keystore at `TMessagesProj/release.keystore`. Without it, builds use Android's debug signing key.
An update must have the same package name and signing key as the installed app.

**Release recovery:** Stable publishes via a manual dispatch with `beta=false`
or a matching `vX.Y.Z` tag; a Beta branch push or `beta=true` dispatch creates a
Beta prerelease. By default, Beta uses the source `appVersionName` if it is
already the next patch after the highest Stable tag; otherwise it uses the next
patch of the newer source or Stable version (or of the source if no Stable tag
exists). Set `beta_base` explicitly for a different version train.
The workflow resumes a draft only when all existing assets
match the verified local files exactly (name, size, SHA-256). A new build of the
same commit may produce different APK bytes, including its build timestamp.
If an interrupted publish leaves mismatched assets, confirm the release is still
a draft and the tag and target commit are the reviewed ones. Inspect the assets;
manually remove only confirmed stale/incomplete files from that draft, or the
three expected assets when rebuilding all three together. Rerun the full workflow
on the reviewed commit with the same channel/version. Do not delete the tag or an
already published release; if the draft identity or target changed, stop and
inspect it manually. The workflow intentionally refuses to overwrite a mismatch
or publish an unverified asset set.

The project is still evolving; plugin compatibility and new UI features can vary by device.
When reporting a bug, include the app version, device, Android version and reproduction steps.
See [credits and licensing](#credits) above.
