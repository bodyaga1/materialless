# Первопроходец / Pioneer

Персональная номерная печать участника ранних версий materialless. Выдача только вручную владельцем ключа официального каталога через «Бейджи» → «Выдать бейдж» → ID/имя получателя → «Выдать „Первопроходца“». Сначала владелец подтверждает, что лично проверил доказательство, затем вводит уникальный серийный номер и подписывает каталог. До успешной публикации печать не считается полученной.

Условия раннего участия, включая границу версий/дат, объявляет команда проекта перед выдачей. Подходит датированное проверяемое свидетельство, связанное именно с аккаунтом получателя: например, старое сообщение об участии в тестировании ранней сборки с этого аккаунта. Одиночный скрин, самоотчёт, текущая версия и количество установок сами по себе не подтверждают право. Не требуйте пароли, коды входа или другие лишние персональные сведения. Статистика установок остаётся анонимной; не связывайте её задним числом с Telegram ID и не используйте для выдачи. Экран выдачи не сохраняет и не отправляет доказательства.

Печать непередаваемая. Владелец каталога может исправить ошибочную выдачу отзывом; не выдавайте отозванный номер другому человеку. Переключение отображения печати в профиле или чате не передаёт владение. Сервис предпочтений принимает только каноническую строку печати, а приложение сверяет её с официально подтверждённым владельцем.

## Compatibility

- Stable display ID: `Long.MIN_VALUE + 200`; canonical example: `materialless Supporter #0071 · 2026-12-29 · Pioneer`. Date is **issuance date**, not a claimed original installation date.
- Signed v1 catalogue record ID: `Long.MIN_VALUE + 3 * (1L << 52) + telegramUserId` with exactly one Pioneer caption and document ID 0. No new fields or signature algorithm.
- This is independent of the legacy three badge slots, guitar extension row, and client access restrictions. Older v1 parsers can verify the original canonical signature and hide the unknown reserved caption; they should not edit the synthetic extension row.
- The preference service is not an issuer. It may store a self-selected caption, but only the owner-signed catalogue establishes ownership. Pioneer must not be added to transferable kind allowlists.
