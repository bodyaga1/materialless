# Native Floating Dock Studio / Нативная студия Floating Dock

The built-in editor is now an Android UI, independent of the Python plugin engine. Settings, launcher button editor and `.fdock` opening from chats enter the native studio; its previews use the actual native dock renderer. Python plugin SDK and externally installed plugins remain supported.

## Compatibility

- The existing `OEFD_` configuration keys, existing indexed appearance presets and `.fdock` schema 1 (including `floating_dock` legacy identifier) remain supported.
- The native editor and the old Studio's saved configuration/style IDs, history and recent colors use the same Studio v1 state. Migration reads previous native arrays when Studio state is absent; it does not delete original data or resurrect deleted Studio entries.
- Ten new appearance presets are kept separate from existing numeric preset IDs; they preserve personal button order, labels, actions, search placement and motion. The style gallery previews a candidate before applying it.
- Old malformed display values are projected safely without overwriting the original preference. Imported invalid values are still rejected.
- The three redundant shipped `.plugin` files have been removed from app assets. User-installed copies and plugin backups are not removed automatically. The compatibility check for previously installed Hide via bot remains.
- `tests/fixtures/legacy_dock/floating_dock_studio.py` is a historical reference used by regression tests, no longer an APK resource or client runtime dependency.

## Verification

Run the normal repository regression suite (`python -m pytest -q tests/`). To ensure the native state tests run rather than skip, set `DOCK_STATE_JSON_JAR` to the verified org.json 20240303 JAR; the PR regression workflow does this. A separate Android instrumentation runner (`tests/run_android_dock_editor.py`) covers the native editor and preview using an Android test host; it requires an Android device or emulator and matching Android SDK/AndroidX libraries. JVM tests and Android-target compilation alone do not prove device rendering.

---

Встроенная студия работает на Java без запуска Python. Старый формат конфигураций `.fdock`, пользовательские стили, история, порядок и настройки кнопок сохранены. Новые стили не занимают идентификаторы прежних пресетов. Предпросмотр использует настоящий Floating Dock; черновики не записываются до подтверждения. Пользовательские сторонние плагины и их резервные копии остаются нетронутыми. Старый Python-код редактора хранится только как эталон для тестов.
