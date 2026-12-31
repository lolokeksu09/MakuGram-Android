# VentryGram 3.2 для Android

Неофициальный клиент Ventry Lab на основе Telegram Android 13.5.0. В этом репозитории хранятся изменения клиента и сценарии, которые применяют их к фиксированной версии Telegram.

[Изменения](CHANGELOG.md) · [Сборка и тесты](docs/BUILD.md) · [Конфиденциальность](docs/PRIVACY.md) · [Границы защиты](docs/SECURITY_2.md)

## Интерфейс

<p>
  <img src="docs/screens/studio-midnight.png" width="31%" alt="Предпросмотр переписки в Ventry Studio">
  <img src="docs/screens/focus-week.png" width="31%" alt="Недельное расписание Focus">
  <img src="docs/screens/insights-hours.png" width="31%" alt="Статистика по часам">
</p>

Снимки версии 3.0 с Android 17. Для демонстрации использованы тестовые данные.

## Установка поверх 3.1, 3.0.4, 3.0 и 2.1

Откройте `VentryGram-3.2-arm64.apk` через системный установщик Android и выберите «Обновить». Сохраните приложение и его данные. Если установщик сообщает о несовместимой подписи, остановите установку и проверьте источник файла.

Пакет владельца — `dev.ventry.gram.web`. В нём параметры Telegram подключаются при запуске. Промежуточный пакет CI подписывается временным ключом. Для следующих обновлений с 4PDA используйте «Настройки → VentryGram → Обновления → Обновить из файла». Поиск выпусков на GitHub работает отдельно.

## Где найти функции

| Задача | Путь |
| --- | --- |
| Собрать ленту из подписок | Меню ⋮ в списке чатов → «Лента каналов» или «Инструменты чатов» → «Лента каналов» |
| Найти фото, видео и документы | «Инструменты чатов» → «Медиа по размеру и дате» |
| Переставить кнопки нижней панели | «Ventry Studio» → «Чаты» → порядок вкладок |
| Включить отдельный PIN | Откройте Vault с помощью системной проверки и выберите PIN |
| Настроить видимость и таймер | «Режим невидимки» и «Режимы и таймер» |
| Изменить внешний вид чатов | «Ventry Studio» → «Чаты», «Диалог» или «Профиль» |
| Управлять папками, шаблонами и закладками | «Инструменты чатов» в настройках или «Инструменты чата» в меню диалога |
| Настроить расписание и тихую доставку | «Ventry Focus» |
| Найти сообщения по дате или выбрать несколько каналов | «Инструменты чатов» → «Поиск и подписки» |
| Настроить скорость загрузки документов | «Загрузки» |
| Найти большие файлы и возможные дубликаты | «Загрузки» → «Анализ файлов» |
| Перенести параметры или сохранить свой набор | «Перенос настроек» или «Ventry Control → Переключить набор» |
| Подготовить отчёт без автоматической отправки | «Помощь и обратная связь» |

Удерживайте раздел, чтобы закрепить его. Для каждого аккаунта можно закрепить четыре раздела. Поиск понимает русские и английские названия. Подробности и ограничения функций указаны в [истории изменений](CHANGELOG.md).

## Структура репозитория

| Путь | Содержимое |
| --- | --- |
| [src](src/org/telegram/makugram) и [resources](resources) | Код Android, настройки и графика |
| [scripts](scripts) | Нативные изменения Telegram, подготовка пакета и проверки |
| [tests](tests) | Тесты Python, JVM и [проверки Android](tests/offline) |
| [quality](quality/README.md) | Условия приёмки и журнал нерешённых задач |
| [docs](docs) | Инструкции, конфиденциальность и [история портирования](docs/history/PORT_HISTORY.md) |

Техническая история сохраняет старые названия проекта и идентификаторы для совместимости. Подробная карта функций — в [FEATURE_PORTS.md](FEATURE_PORTS.md), результаты ранних проверок — в [ACCEPTANCE.md](ACCEPTANCE.md).

## Источники и лицензия

Оригинальный автор MakuGram Desktop — Mark Adderly. Благодарим pon4ikisdonut (MakuGramR) и участников Telegram за вклад в исходные проекты. VentryGram представляет собой независимую Android-адаптацию. Условия лицензирования и исходное авторство сохранены.

- [MakuGram Desktop 1.2.1](https://github.com/MarkAdderly/MakuGram/tree/fac5116004d05239311e5272d5779544205feacc) — текущий ориентир.
- [MakuGram 1.1.0](https://github.com/MarkAdderly/MakuGram/tree/v1.1.0), commit `d66b02157f6402bb1da3c80b4f3efbfac9e0ed11` — оригинальные авторы и GPLv3 с исключением OpenSSL.
- [Telegram Android 13.5.0](https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d) — базовый commit `6121048fa20114a8a44534ffad0758a5587be63d`.
- [MakuGram settings](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/settings_makugram.cpp), [filter](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/makugram_filter.cpp), [settings logic](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/makugram_settings.cpp).
- [Android SettingsActivity](https://github.com/TelegramMessenger/Telegram-Android/blob/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java), blob `9bd4995bf576ccb9da500d4574d13836de1cda0c`.
- [Android build instructions](https://github.com/TelegramMessenger/Telegram-Android/blob/6121048fa20114a8a44534ffad0758a5587be63d/README.md).

Код overlay — [GPL-3.0-only](LICENSE). Лицензии и уведомления upstream сохраняются. Перед любым распространением APK необходимо обеспечить предоставление полного соответствующего исходного кода и соблюдение лицензий, включая зависимости. Права на бренд и графику проверяются отдельно. Не использовать оригинальный логотип Telegram для публичного продукта.
