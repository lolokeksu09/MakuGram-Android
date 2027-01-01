# Сборка и проверка VentryGram

## Рабочее дерево

Используйте Linux, Git, Python 3.11+, JDK 17, Android SDK и Build Tools 36.0.0. Для проверки конфигурации нужен пакет Python `cryptography`. Пути к инструментам Android и Java должны быть в PATH. Версии Gradle, NDK и подмодули определяет зафиксированная версия Telegram. Настройки CI находятся в [android-debug.yml](../.github/workflows/android-debug.yml).

Запускайте команды из корня репозитория. Подготовка загружает Telegram и его подмодули и требует нового пути. Существующее рабочее дерево скрипт не перезапишет.

```sh
bash test.sh
python3 -m unittest discover -s tests -p 'test_*.py'
python3 scripts/feature_quality.py
git diff --check
bash prepare.sh ../telegram-ventrygram
```

Первая команда выполняет прямые Java-проверки и часть Python-наборов. Следующая запускает все обнаруженные Python-наборы, включая интеграцию и проверки подписи. Складывать их счётчики нельзя. Ключи и файлы для проверок подписи создаются в изолированных каталогах.

## Один эмулятор Android 17

Для проверки выпуска используйте три маркера из раздела ниже в одном коммите рабочей ветки. Задание ARM64 собирает пакет для телефона. Отдельное задание запускает один эмулятор x86_64 с API 37. [Сценарий](../tests/offline/PrivacyCheck.java) требует пустых слотов и отсутствия сети. Временные аккаунты создаются внутри теста. Проверки включают изоляцию настроек, все сочетания Ghost, повторное открытие, таймер, перенос настроек, редактор видео и отрисовку экранов на русском и английском языках. Отдельные снимки вариантов отображения используют тот же эмулятор.

Для приёмки сохраните SHA коммита, номер запуска, результаты заданий, контрольную сумму пакета и отпечаток сертификата. Не переносите результаты проверки эмулятора на реальный вход, серверную видимость действий и работу ARM64 на телефоне. Проверьте обновление поверх предыдущей подписанной версии на отдельном тестовом устройстве с разрешённым тестовым аккаунтом.

## Local owner configuration

The CI preview contains no owner's Telegram app data. For an isolated ARM64 build
without running emulators, use the tags `[ventry-arm64] [maku-preview]` on a push
to the port branch. Add `[ventry-ui17]` to check the settings on a single disconnected Android 17 emulator in parallel. This uses synthetic local accounts. The existing emulator and acceptance modes remain separate.
Check the artifact digest against the expected source revision. Use the preview matching the VentryGram package name and verify its version code exceeds the installed one. Use Python 3.11+
with `cryptography`, JDK 17, and Android build-tools 36.0.0 on PATH outside CI.
Keep all private files and output outside Git.

```sh
python3 scripts/owner_api.py "$PREVIEW_APK" "$OWNER_APK" --sha256 "$PREVIEW_SHA256" --keystore "$OWNER_P12"
```

The two local prompts accept the application's API ID and hash. Alternatively use
`--config` with a private JSON file containing `api_id` and `api_hash`. For migration,
`--previous` accepts only an owner-signed 3.0.2 APK with the old plaintext record.
Keep an independent private copy of your developer configuration for future builds.

The finalizer uses a new random AES-256-GCM key for each build. It authenticates
the package, version, version code and signing certificate with the configuration.
The key is compiled into a separate class in the signed base APK. This deters
casual archive inspection. Anyone able to analyze or control the client can
still recover its shared configuration. The signing key stays outside the APK.
The older 3.0.2 APK still exposes the values. Keep it private.

A saved on-device override takes priority and remains protected by Android Keystore.
On fresh installs the app uses the packaged settings before Telegram connections
are initialized. It does not duplicate the bundled pair in the local override.
This process does not configure Firebase or include login codes, passwords or sessions.

## Что проверять вручную

- На тестовом аккаунте сверить видимость статусов с другого устройства. Включить и отменить таймер Ghost, сменить профиль и проверить исключения.
- Заблокировать устройство во время просмотра Vault. Проверить возврат, отмену системного запроса и смену аккаунта.
- В открытой переписке проверить вставку шаблона, переход к закладке после удаления исходного сообщения, переключение языка перевода и отмену выбора внешнего приложения.
- В воспроизведении задачи `CURRENCY_SOURCE` изменить сообщение с суммой, свернуть и повторно открыть переписку. Убедиться, что старый диалог конвертации не срабатывает на новом тексте. Задача остаётся в [журнале проверок](../quality/feature-state.json) до приёмки в реальном диалоге.
- Сверить обновление и цветовые схемы на ARM64 с установленным клиентом и тем же сертификатом.

## Проверка 3.1

Выполните `bash test.sh` и `python3 -m unittest discover -s tests`. Тесты в `tests/test_delivery31.py` проверяют задержку между запросами, смену аккаунта, границы дня, перенос настроек и расчёт времени кадров. Проверки экрана на Android используют тестовые данные. Они не подтверждают доставку уведомлений, фактическую скорость сети или синхронизацию с сервером.

## Проверка 3.2

Наборы test_feed32, test_studio32, test_chat32 и test_privacy32 входят в test.sh. Отдельно проверяйте работу с реальными данными на тестовом аккаунте. Выберите два канала, проверьте порядок постов и переход к исходному сообщению. При смене аккаунта ответы от предыдущего не должны появляться. Проверьте обновление поста при открытой ленте, скрытые чаты, отмену перевода, доступ через Vault и восстановление порядка кнопок после перезапуска.

## Проверка 3.3

Запустите test.sh и python3 -m unittest discover -s tests. Новые проверки входят в test_ventry33, test_chat33, test_feed33 и test_studio33. Для сравнения запуска используйте отдельные замеры am start -W, gfxinfo во время запуска и число кадров за пять секунд без действий. Не приравнивайте графику на программном эмуляторе к производительности телефона.

На тестовом устройстве с установленной 3.2 проверьте подпись, обновление без удаления и сохранность основной ленты. Создайте и переименуйте вторую ленту, проверьте отмену запросов при смене аккаунта. Проверьте числа для личного чата с известной историей, запрет перевода при отсутствии прав, исправления и удаление сообщений. Проверьте фильтр меню, приоритет и недоступные действия, переход к диалогу в Studio, восстановление после перезапуска, отмену настройки кеша и поведение энергосбережения. Сравните плавность прокрутки при 60 и 120 Гц на одном устройстве. Для этих сценариев используйте только тестовые данные.

## Проверка 3.4

Запустите `python3 tests/test_settings34.py` для проверки структуры, поиска, переноса закреплений и раздельного сохранения. В сценарии Android 17 используются только временные слоты без сети. Сценарий проверяет переходы между пятью парами вкладок, старые кнопки, изоляцию аккаунтов, оба направления сохранения при ошибке в соседнем черновике и видимость элементов Studio. Для проверки реального обновления установите подписанную версию 3.4 поверх 3.3 на отдельном тестовом телефоне. Сверьте перенесённые ярлыки и прямые переходы без сброса настроек.

## Проверка 3.5

Выполните `python3 -m unittest discover -s tests -p test_ventry35.py`. В изолированной среде Android проверьте смену пользователя, повторную проверку отправителя, независимые палитры, переход из поиска в свёрнутый блок, работу профилей и отмену при изменении исходных параметров. Тестовые APK 101 и 102 проверяют запись, обновление и перезапуск отдельного пакета на двух синтетических профилях с форматами настроек 3.3 и 3.4.

Пользовательскую установку проверяют отдельно на тестовом ARM64-устройстве с одним сертификатом и аккаунтом для тестов. Обновите с 3.3 или 3.4 без удаления приложения. Сверьте авторизацию, вкладки, старые кнопки, облачные чаты, новые уведомления и поведение конвертера после правки сообщения и возврата в чат. Сравнивайте время запуска, память и частоту кадров при одинаковых условиях на одном аппарате. Эмулятор не подтверждает расход заряда и плавность на 120 Гц.
