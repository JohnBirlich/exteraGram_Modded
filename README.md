# exteraGram_Modded

Модифицированная сборка [exteraGram](https://github.com/exteraSquad/exteraGram) для Android с исправлениями безопасности, стабильности, многопоточности и автоматизированным CI/CD-пайплайном сборки APK.

## Версия

- **App version**: `13.2.2.1` (`versionCode` `7304`)
- **Release tag**: `v13.2.2.1`

## Основные исправления

### Python Plugins SDK (`plugins-pysdk`)
- **`plugins-pysdk/src/elyxcore/_dev_server.py`**: защита от path traversal через `_resolve_plugin_path`, корректное создание родительских каталогов для файловых операций (`created` / `modified` / `moved`), устранение дублирующего рекурсивного обхода в `_handle_elyx_compare_folder`.
- **`plugins-pysdk/src/dev_server.py`**: корректное декодирование многобайтовых UTF-8 последовательностей, разрезанных между чанками сокета (`codecs.utf_8_decode(..., False)`), и устранение race condition при запуске потока сервера (`_is_running`).
- **`plugins-pysdk/src/_sdk_version.py`**: проверка `engine` и `basePluginClass` на `null` в `CleanupPluginHook`.

### Android / Java / Kotlin / JNI (`TMessagesProj`)
- **AI / Сеть (`AiConfig.kt`, `ProxyDns.java`)**: шифрование API-ключей AI-сервисов через Android Keystore (`AES/GCM/NoPadding`, совместимая миграция legacy-ключей); синхронизация инициализации слушателя `ProxyDns`, беззнаковое чтение полей DNS-пакета и проверка границ `ByteBuffer`.
- **AdBlock (`AdBlockManager.java`, `SubscriptionsManager.java`, `WebAdBlocker.java`)**: очистка очереди коллбэков при ошибке загрузки библиотеки, HTTPS-валидация `! Redirect:` подписок, SHA-256 имена кэш-файлов фильтров (с миграцией старых Base64-файлов), оптимизированный подсчёт правил и криптографически стойкая генерация имени JS-bridge через `SecureRandom`.
- **Плагины и watchdog (`PipController.kt`, `PluginsWatchdog.kt`, `NativeCrashHandler.kt`, `native_crash_handler.cpp`, `AnalyzerLoader.c`)**: сериализация доступа к реестру зависимостей через `registryLock` и отказ от небезопасного `installLocks.clear()`, стек вызовов на поток в `PluginsWatchdog` для вложенных хуков, полная очистка `.elyx`-директорий при принудительном удалении, синхронное сохранение флага нативного краша (`.commit()`), проверка `null` и корректное освобождение `dlclose` в JNI-загрузчике.
- **Бэкапы и утилиты (`InvisibleEncryptor.java`, `PreferencesUtils.java`, `RemoteUtils.java`, `AppUtils.java`)**: корректная обработка пустых строк и невалидных символов при кодировании/декодировании, null-проверки импорта настроек и сообщений `RemoteUtils`, устойчивое сравнение версий со строковыми суффиксами.

## Сборка и тестирование

### 1. Подготовка окружения

1. Клонируйте репозиторий вместе с сабмодулями:
   ```bash
   git clone --recursive <repo-url>
   cd exteraGram_Modded
   ```
2. Скопируйте `API_KEYS.example` в `API_KEYS` и заполните `APP_ID`, `APP_HASH` (с https://core.telegram.org/api/obtaining_api_id) и параметры keystore (если требуется релизная подпись; при отсутствии `API_KEYS` и `TMessagesProj/config/exteraGram.jks` сборка использует безопасные fallback-значения).
3. Для сборки `full`-версии требуется Python 3.11 (`BUILD_PYTHON` или `python.build` в `local.properties`).

### 2. Тесты

**Python SDK (офлайн, на базе стандартного `unittest`):**
```bash
python3 -m unittest discover -s plugins-pysdk/tests -v
```

**JVM unit-тесты Android-модуля:**
```bash
./gradlew :TMessagesProj:testLiteBetaDebugUnitTest
```

### 3. Сборка APK

```bash
# Универсальные APK (full + lite)
./gradlew assembleLiteAndFullAfatRelease

# Или через Docker
docker build -t exteragram-builder .
docker run --rm -v "$PWD":/home/source exteragram-builder
```

### 4. GitHub Actions CI & Release

- **`.github/workflows/ci.yml`**: запускает unit-тесты Python SDK и Gradle-проверку при `push` и `pull_request`.
- **`.github/workflows/release.yml`**: при пуше тега `v*` (например, `v13.2.2.1`) или ручном запуске (`workflow_dispatch`) собирает релизные APK (`full` и `lite`, `universal` и `arm64-v8a`), при наличии секретов подписывает их (или генерирует/использует временный keystore для тестируемых сборок, либо прикладывает подписанные/неподписанные APK с SHA-256 чексумами) и публикует GitHub Release в стиле `exteraSquad/exteraGram/releases`.
