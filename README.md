<div align="center">

<img src="TMessagesProj/src/main/res/mipmap-xxxhdpi/ic_launcher_materialless_light_round.png" width="120" alt="materialless light">

# materialless

Неофициальный Telegram-клиент для Android с Material 3 Expressive, собственной интерактивной орбитой печатей, глубокой персонализацией и плагинами exteraless.

[Стабильная версия](https://github.com/bodyaga1/materialless/releases/latest) · [Бета-версии](https://github.com/bodyaga1/materialless/releases) · [Сообщить об ошибке](https://github.com/bodyaga1/materialless/issues) · [Telegram](https://t.me/oppochatt)

[Возможности](#возможности) · [Орбита печатей](#seal-orbit) · [Сборка](#сборка) · [English](#english)

</div>

## О проекте

materialless — форк [exteraless](https://github.com/exteraless/exteraless), основанного на
[NagramX](https://github.com/risin42/NagramX). Изменения этого форка сосредоточены на интерфейсе:
Material 3 Expressive, навигации, профилях, списке чатов, поле ввода, мультимедиа, звонках и анимациях.

Проект развивается. Совместимость отдельных плагинов и работа новых элементов интерфейса
могут отличаться между устройствами.

| Параметр | Значение |
| --- | --- |
| Android | 7.0 и новее, `minSdk 24`, `targetSdk 36` |
| Архитектуры | `arm64-v8a`, `x86_64` |
| Имя пакета | `com.materialless.app` |
| Python для плагинов | 3.11, модифицированный runtime Chaquopy |

## Возможности

Ниже — основные возможности стабильной ветки и направление развития materialless. Конкретный набор функций зависит от версии; актуальные изменения перечислены в заметках релизов.

| Раздел | Что умеет materialless |
| --- | --- |
| **Интерфейс** | Material 3 Expressive и Monet, выбор стиля шапок, карточки чатов и настроек, настраиваемые цвета, фигуры, шрифты, иконпаки и анимации. |
| **Навигация** | Плавающая нижняя панель, настраиваемые кнопки, подписи и порядок, группировка настроек, поиск и интерактивный мастер первого запуска. |
| **Профили** | Студия профиля: форма, рамка и положение аватара, цвета и живые обложки, публичное оформление и быстрый профиль в чате. |
| **Коллекционные печати** | Нумерованные 3D-печати со своими эффектами, отдельный выбор и порядок витрины, сворачиваемая витрина, до восьми интерактивных печатей вокруг аватара. Передача доступна для подходящих подтверждённых печатей. |
| **Чаты** | Настраиваемые действия свайпом, оформление конкретных чатов, полноэкранный редактор сообщений, реакции, нижний листаемый предпросмотр чатов и меню действий. |
| **Медиа и звонки** | Выбор плеера materialless или exteraGram, голосовые и круглые видеосообщения, переработанные истории и панели звонков. |
| **Плагины** | Форматы `.plugin`, `.elyx`, `.eaf`, журнал активности, разрешения, импорт/экспорт и отключение после повторных сбоев. |
| **Обновления** | GitHub Stable/Beta, автопроверка и подробная история версий. |

<a id="seal-orbit"></a>

### Орбита печатей materialless

Интерактивная орбита коллекционных печатей — **собственная разработка проекта materialless**:
отдельная система компоновки вокруг аватара, интеграция нумерованных 3D-коллекционных моделей
и управление их поведением. До восьми печатей можно перемещать и бросать; после отпускания
они пружинисто возвращаются к траектории, расталкивая соседние пузыри. Контур учитывает форму,
размер и положение аватара, а выбор объектов для орбиты не зависит от порядка витрины.

Основная реализация: [ProfileSealOrbitView](TMessagesProj/src/main/java/app/exteraless/badges/ProfileSealOrbitView.java),
[SealOrbitGeometry](TMessagesProj/src/main/java/app/exteraless/badges/SealOrbitGeometry.java).
Физика пружин используется совместно с орбитой NFT-подарков. Альтернативный режим стеклянных капель
и соответствующие эффекты адаптированы из exteraGram; [описание и авторство заимствованного кода](docs/exteragram-seal-orbit.md).

Авторство оригинальных элементов реализации принадлежит проекту materialless и соответствующим авторам.
При использовании кода сохраняйте авторские уведомления и соблюдайте GPL-3.0 и применимые лицензии
сторонних компонентов. Это не ограничивает права, предоставленные GPL.

### Что отличает materialless

- **Единый визуальный язык.** Выразительные формы, тематические цвета и поверхности, связанные группы
  кнопок, морфинг и пружинные переходы; редизайны можно отключить.
- **Профиль как личное пространство.** Студия аватара, рамок и обложки, оформление из цветов фотографии,
  коллекционные печати, музыка и персональные настройки вместо одного фиксированного шаблона.
- **Навигация под себя.** Настраиваемый Floating Dock, порядок и действия кнопок, свайпы и быстрый
  предпросмотр чатов; не требуется привыкать к одной навигационной схеме.
- **Знакомый Telegram.** Сохраняются привычные чаты, группы, медиа, звонки и выбор отдельных
  оригинальных элементов вместо замены интерфейса целиком.
- **Открытая разработка.** Код, история изменений, проверки и инструкции сборки доступны в репозитории;
  стабильная версия отделена от экспериментальной.

<a id="development"></a>

### Разработка следующей версии (1.9.5)

В тестовой ветке дорабатываются независимая iOS-компоновка шапок и Telegram Liquid Glass,
нативная [студия Floating Dock](docs/floating-dock-native.md), [запись кружков в стиле iOS](docs/ios-round-recorder.md)
с изменяемыми локальными формами, [Material 3 Expressive](docs/material3-expressive-polish.md)
для кнопок и индикаторов, предпросмотр пересылки, меню аккаунтов и плавные переходы профиля.
Орбита получает последовательное появление из-за аватара и пульсацию под музыку.
Это описание разработки, а не обещание наличия всех функций в опубликованном Stable APK.

Возможности режима призрака, сохранения удалённых сообщений и истории правок унаследованы от основы.
Подробнее: [музыкальный плеер](https://github.com/bodyaga1/materialless/blob/beta/docs/exteragram-music-player.md),
[круглые видеосообщения](https://github.com/bodyaga1/materialless/blob/beta/docs/native-round-video.md),
[приватный аккаунт бота](https://github.com/bodyaga1/materialless/blob/beta/docs/bot-privacy.md).

**Статистика активных установок.** Участие добровольное. Счётчик использует случайный код
установки, версию клиента и время активности, а не Telegram ID, номер телефона, контакты или сообщения.
Cloudflare обрабатывает сетевой адрес при соединении; сам счётчик его не хранит.
Управлять согласием и удалением данных можно в настройках статистики.
[Описание реализации и приватности](https://github.com/bodyaga1/materialless/blob/beta/server/active-installs/README.md).


Часть функций включается отдельно: **Настройки → Настройки materialless**.
Настройки exteraless и AyuGram находятся внутри этого раздела и сгруппированы по назначению.
Чтобы вернуться к оформлению exteraless, отключите **Оформление и навигация → Редизайны materialless**.
В том же разделе можно отдельно отключить **Material 3 Expressive** для компактного экрана настроек.
Разрешения плагинов помогают контролировать доступ, но не заменяют проверку доверия к их авторам.

## Установка и обновление

Скачайте APK в [Releases](https://github.com/bodyaga1/materialless/releases).
В разделе **Assets** последнего Stable-релиза (`vX.Y.Z`) выберите файл `materialless-v…apk`.
Если вы намеренно хотите предварительную версию, выберите Beta-релиз.
Архивы **Source code** содержат исходный код приложения.
Для большинства телефонов подходит `arm64-v8a`; универсальный APK содержит обе архитектуры.

Обновление поверх установленной версии требует того же имени пакета и ключа подписи.
APK, собранный со своим ключом, не заменит установленную сборку с другой подписью.

Актуальные изменения: [RU](https://github.com/bodyaga1/materialless/blob/beta/.github/changelog/ru.md) ·
[EN](https://github.com/bodyaga1/materialless/blob/beta/.github/changelog/en.md).
Внутри APK есть история изменений; в Assets соответствующего релиза также публикуются файлы ревизий.

Stable — рекомендованный канал для повседневного использования. Beta — предварительные сборки,
в которых появляются новые функции и могут встречаться визуальные или функциональные ошибки.

## Сборка

Нужны JDK 21, Python 3.11 и Android SDK. Версии инструментов заданы в Gradle:
SDK 37, targetSdk 36, Build Tools 36.0.0, NDK 27.2.12479018 и CMake 3.31.6 или новее.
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

Для сборок Beta счётчик активных установок по умолчанию выключен без заданного HTTPS-адреса
`MATERIALLESS_ACTIVE_INSTALLS_URL`. Подробнее — [конфигурация сервиса](https://github.com/bodyaga1/materialless/blob/beta/server/active-installs/README.md).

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

В актуальной Beta-ветке автопубликация в Telegram настроена только для Stable:
баннер и проверенный APK отправляются в [канал обновлений](https://t.me/hackrealese).
Beta доступна через GitHub и встроенные обновления. Для рассылки нужны секреты бота и Telegram API;
они не требуются для получения артефакта в Actions. Шаблон, шрифты, маршрутизация по каналам и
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

Экспериментальные функции exteraGram 13.5.0 адаптированы из [исходного кода exteraGram](https://github.com/exteraSquad/exteraGram/tree/216aa7de4398173b2b7e484e08aba1a81300f521) с сохранением авторства и применимых условий GPL-3.0-or-later. Форма видеосообщений в этой версии меняется локально: протокол Telegram 237 и формат отправки остаются прежними.
Отдельная [альтернативная анимация печатей](docs/exteragram-seal-orbit.md) адаптирует стеклянные капли и связанные эффекты exteraGram к собственной траектории, физике взаимодействия и 3D-печатям materialless.

Лицензия репозитория — [GNU GPL v3](LICENSE). Для сторонних компонентов действуют их лицензии, включая [дополнительные условия exteraGram](ADDITIONAL_TERMS.exteragram.md). Проект не является официальным приложением Telegram.

## English

**materialless** is a Telegram client for Android, forked from
[exteraless](https://github.com/exteraless/exteraless) and NagramX. It is an unofficial
Telegram client with Material 3 Expressive, configurable navigation, profile customization,
media tools and exteraless plugins.

The overview describes the stable client and the direction of development. See the release notes for features available in a particular build.

- **Interface:** Material 3 Expressive, Monet, selectable header styles, chat and settings cards, icon packs, fonts, shapes and animation preferences.
- **Navigation:** customizable floating navigation, grouped settings, search and interactive onboarding.
- **Profiles:** Profile Studio, avatar shapes, frames and placement, live covers, public profile styling and quick profiles in chats.
- **Collectible seals:** numbered 3D collectibles with individual particles, independent ordered compact showcase and up to eight draggable seals around the avatar. The showcase can be hidden; transfers are available for eligible verified seals.
- **Chats and media:** message swipe actions, per-chat styling, live bottom chat preview, full-screen composer, redesigned stories and call controls, Materialless/exteraGram player selection and native round-video features.
- **Plugins:** exteraless formats, permission controls, logs, import/export and failure recovery.
- **Updates:** Stable/Beta via GitHub, automatic checks and version history.

### The materialless seal orbit

The interactive collectible seal orbit is **an original materialless project development**:
its profile-aware layout, integration of numbered 3D collectibles and interaction design.
Up to eight seals can be dragged and thrown; they spring back toward their moving targets,
pushing neighboring bubbles aside. The trajectory adapts to avatar placement and geometry,
and the orbit selection is independent of the showcase order.

Implementation: [ProfileSealOrbitView](TMessagesProj/src/main/java/app/exteraless/badges/ProfileSealOrbitView.java)
and [SealOrbitGeometry](TMessagesProj/src/main/java/app/exteraless/badges/SealOrbitGeometry.java).
The spring solver is shared with the NFT gift orbit. The optional glass-drop renderer and related effects
are adapted from exteraGram; see [upstream attribution](docs/exteragram-seal-orbit.md).
Please retain applicable copyright notices and comply with GPL-3.0 and third-party licenses when redistributing
derivative code. This notice does not restrict any GPL-granted rights.

### What makes materialless different

- **A cohesive visual language:** theme-aware Material 3 Expressive surfaces, connected controls,
  pressure morphs and spring transitions, with optional redesigns.
- **A personal profile:** avatar and cover customization, profile-derived colors, collectible
  seals, and profile music.
- **Your navigation:** an adjustable Floating Dock, configurable swipe actions and a live chat preview.
- **Familiar Telegram functionality:** established messaging, groups, media and calls, with a choice
  of original and redesigned components.
- **Open development:** source history, build instructions, regression checks and separate release channels.

### In development (1.9.5)

Test builds explore independent iOS header layout and Telegram Liquid Glass,
the [native Floating Dock Studio](docs/floating-dock-native.md),
[optional iOS-style round-video controls](docs/ios-round-recorder.md),
[Material 3 Expressive interaction and progress polish](docs/material3-expressive-polish.md),
the forward preview and account switcher, plus avatar-origin seal transitions and music-reactive pulses.
These are development features, not a claim that every one is available in the published Stable APK.

**Optional active-install statistics:** a random installation code, client version and activity time are used for approximate counts. No Telegram ID, phone number, contacts or messages are collected. Cloudflare processes network addresses during connections; the counter does not store them. Participation is voluntary and can be changed in settings. [Privacy and implementation](https://github.com/bodyaga1/materialless/blob/beta/server/active-installs/README.md).

- Android 7.0+, `arm64-v8a` and `x86_64`.
- Package: `com.materialless.app`.
- [Stable download](https://github.com/bodyaga1/materialless/releases/latest),
  [all releases and betas](https://github.com/bodyaga1/materialless/releases),
  [current release notes](https://github.com/bodyaga1/materialless/blob/beta/.github/changelog/en.md),
  [issues](https://github.com/bodyaga1/materialless/issues).
- Some features are optional: open **Settings → materialless settings**.
- All client options, including inherited exteraless and AyuGram features, are grouped there by purpose.
  Turn off **Appearance and navigation → Materialless redesigns** to return to the exteraless appearance.
  In the same section, turn off **Material 3 Expressive** for a compact settings screen.

For installation, open [Releases](https://github.com/bodyaga1/materialless/releases) and choose
`materialless-v…apk` under **Assets** in the latest Stable release (`vX.Y.Z`), or a Beta pre-release if you deliberately want that channel. Betas may contain unfinished features and visual regressions.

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
The current Beta branch publishes Stable releases to Telegram when configured; Beta APKs are distributed through GitHub and in-app updates.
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
