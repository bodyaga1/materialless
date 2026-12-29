# Публикация релизов materialless в Telegram

`Release Build` отправляет два сообщения **только после новой успешной публикации
проверенного Stable GitHub Release**. Beta-релизы по-прежнему публикуются на
GitHub и доступны для OTA, но в Telegram автоматически не отправляются. Уже опубликованный
релиз не рассылается повторно; `[skip telegram]` в сообщении коммита оставляет
только GitHub/OTA. Скрипт использует тот же APK, SHA-256 и `revisions-ru.md`, что и
публикация GitHub, а не последний произвольный файл из директории сборки.

## Файлы для оформления

Готовый согласованный дизайн включён в каталог `Tools/release_poster/`:
тёплый фон, тонкий центральный разделитель, объёмный знак materialless с
деликатным рельефным рисунком. Левая половина шаблона не содержит текста:
генератор рисует название, номер и плашку на лету. Обе темы используют один
шаблон; Stable выделяется медным, Beta — голубым статусом. Для стабильных
ревизий (например, `1.9.4 v2`) указывается `RELEASE · REV 2` над номером.

| Имя | Требование |
| --- | --- |
| `banner_base.png` | Готовый PNG 1440×810, фон около `#211510`, разделитель посередине, логотип справа, чистая левая половина. Максимум 10 МБ для Telegram; изображение не должно превышать ограничения `sendPhoto` по размерам. |
| `PlusJakartaSans-Bold.ttf` | Оригинальный статический шрифт Bold для названия, статуса и подписи. |
| `PlusJakartaSans-ExtraBold.ttf` | Оригинальный статический шрифт ExtraBold для номера версии. |
| `OFL.txt` | Лицензия SIL Open Font License 1.1 для шрифтов. |

Шрифты и лицензия взяты из [официального проекта Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans/tree/18d1cd2f7ea10481919d2f05c1f7064b7307fc26/fonts/ttf)
без изменения файлов. Объёмный знак в шаблоне построен на основе исходного
`TMessagesProj/src/main/res/drawable-nodpi/logo_flower_transparent.png`.
При замене графики сохраните чистую левую половину и свободное место перед
разделителем. При отсутствии любого файла генератор выдаёт понятную ошибку, а
не заменяет его неявно.

## Секреты GitHub Actions

В **Settings → Secrets and variables → Actions → New repository secret**:

| Секрет | Значение |
| --- | --- |
| `TG_BOT_TOKEN` или `UPDATER_BOT` | Токен бота, добавленного администратором в целевые каналы/группы; нужны права на публикацию фото и документов. Если заданы оба секрета, используется `TG_BOT_TOKEN`. |
| `TG_API_ID` | Числовой API ID с my.telegram.org для MTProto. |
| `TG_API_HASH` | API hash для того же приложения. |
| `TG_CHAT_ID` | Основной адрес: `-100…` или `@username`. |
| `TG_BETA_CHAT_ID` | Только для отдельного ручного запуска CLI (не используется автоматическим workflow). |
| `TG_TOPIC_ID` | Необязательно: числовой ID темы основного форума. |
| `TG_BETA_TOPIC_ID` | Только для отдельного ручного запуска CLI (не используется автоматическим workflow). |

Без токена (любое из двух имён), ID/hash API и ID чата workflow пропустит отправку до установки
зависимостей. Секреты не нужны для APK, GitHub Release или локального dry-run.
Код ошибки Telegram не отменяет готовый GitHub Release. Не публикуйте токены в
логах или файлах. Для приватного числового канала бот должен иметь доступ по
MTProto; если адрес не удалось разрешить, публикация останавливается до отправки
баннера.

## Проверка без публикации

Из корня репозитория (Python 3.11+). На этапе dry-run допустимы только локальные тестовые файлы, секреты и настоящий канал не нужны:

```bash
python -m pip install -r Tools/release_poster/requirements.txt
python Tools/release_poster/generate_banner.py \
  --version 1.9.4-beta.2 --channel beta --output /tmp/release-banner.png

APK='TMessagesProj/build/outputs/apk/release/<точное-имя-APK>.apk'
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
python Tools/release_poster/publish_release.py --dry-run \
  --apk "$APK" --sha256 "$SHA" --version 1.9.4-beta.2 --channel beta \
  --release-url 'https://github.com/bodyaga1/materialless/releases/tag/1.9.4-beta.2' \
  --revisions TMessagesProj/build/generated/revisionNotes/changelog/revisions-ru.md \
  --banner /tmp/release-banner.png
```

Для Stable передайте фактический ярлык из `TMessagesProj/build/release-version.txt`
(например, `1.9.3 v2`), `--channel stable` и его URL. Для Beta при отсутствии точной
Beta-секции в сгенерированном файле ручной dry-run может использовать `--release-notes` с Markdown
**того же опубликованного релиза**, не соседней версии. Dry-run не отправляет
сообщения; проверяет HTML и размер подписи, сохраняет PNG и выводит обе подписи.

```bash
python -m pip install pytest PyYAML
python -m pytest -q tests/test_release_poster_*.py tests/test_ota_delivery.py
```

## Поведение после ошибок

Первый пост — фото с HTML-ченджлогом и кнопками через Bot API, второй — тот же
проверенный APK через MTProto (Telethon + cryptg, `silent=True`). Отправка начинается
лишь после проверок обеих подписей и адреса. Режим отправки двух сообщений не
является атомарной транзакцией Telegram. При обрыве запроса не повторяйте оба
поста автоматически: неизвестно, успел ли Telegram принять последний запрос.
Если баннер уже пришёл, а APK нет, проверьте канал и доставьте только недостающий
файл из того же GitHub Release вручную. Не пересоздавайте релиз и не удаляйте
его тег. Повторный запуск Release Build не пересылает уже опубликованный релиз.
