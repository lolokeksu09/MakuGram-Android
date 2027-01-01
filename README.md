# VentryGram 3.6 для Android

VentryGram — неофициальный клиент Ventry Lab на основе Telegram Android 13.5.0. В нём можно собирать посты каналов в общую ленту, переводить сообщения прямо в чате и настраивать оформление отдельных диалогов.

[Настройки](docs/SETTINGS.md) · [Изменения](CHANGELOG.md) · [Сборка и тесты](docs/BUILD.md) · [Конфиденциальность](docs/PRIVACY.md) · [Границы защиты](docs/PROTECTION.md)

<p>
  <img src="docs/screens/intro-01.png" width="31%" alt="Первый запуск VentryGram">
  <img src="docs/screens/studio-midnight.png" width="31%" alt="Оформление диалога в Ventry Studio">
  <img src="docs/screens/insights-hours.png" width="31%" alt="Статистика активности по часам">
</p>

Снимки VentryGram 3.6 на эмуляторе Android 17 с тестовыми данными.

## Установка и обновление

Откройте `VentryGram-3.6-arm64.apk` в системном установщике Android. Если приложение уже установлено, выберите «Обновить». При несовместимой подписи остановите установку и проверьте источник APK. Не удаляйте приложение и его данные.

Пакет владельца — `dev.ventry.gram.web`. Для обновления нужен APK с прежней подписью. Промежуточный пакет CI подписывается временным ключом. Файл с 4PDA можно выбрать в разделе «Настройки → VentryGram → Система → О приложении → Обновить из файла». Поиск выпусков на GitHub работает отдельно.

## Для разработчиков

Репозиторий содержит изменения VentryGram. Скрипт [prepare.sh](prepare.sh) загружает зафиксированную ревизию Telegram Android в отдельный каталог и применяет к ней изменения. Перед запуском подготовьте [окружение](docs/BUILD.md).

```sh
bash test.sh
bash prepare.sh ../telegram-ventrygram
```

| Каталог | Назначение |
| --- | --- |
| [src](src/org/telegram/makugram) и [resources](resources) | Код Android, настройки и графика |
| [scripts](scripts) | Интеграция с Telegram, сборка и проверка пакетов |
| [tests](tests) | Тесты Python, JVM и [проверки Android](tests/offline) |
| [quality](quality/README.md) | Критерии приёмки и журнал проверок |
| [docs](docs) | Инструкции, конфиденциальность и снимки интерфейса |

## Источники и лицензия

Оригинальный автор MakuGram Desktop — Mark Adderly. Благодарим pon4ikisdonut (MakuGramR) и участников Telegram за вклад в исходные проекты. VentryGram представляет собой независимую Android-адаптацию. Условия лицензирования и исходное авторство сохранены.

- [MakuGram Desktop 1.2.1](https://github.com/MarkAdderly/MakuGram/tree/fac5116004d05239311e5272d5779544205feacc) — текущий ориентир.
- [MakuGram 1.1.0](https://github.com/MarkAdderly/MakuGram/tree/v1.1.0), commit `d66b02157f6402bb1da3c80b4f3efbfac9e0ed11` — оригинальные авторы и GPLv3 с исключением OpenSSL.
- [Telegram Android 13.5.0](https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d) — базовый commit `6121048fa20114a8a44534ffad0758a5587be63d`.
- [MakuGram settings](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/settings_makugram.cpp), [filter](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/makugram_filter.cpp), [settings logic](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/makugram_settings.cpp).
- [Android SettingsActivity](https://github.com/TelegramMessenger/Telegram-Android/blob/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java), blob `9bd4995bf576ccb9da500d4574d13836de1cda0c`.
- [Android build instructions](https://github.com/TelegramMessenger/Telegram-Android/blob/6121048fa20114a8a44534ffad0758a5587be63d/README.md).

Код overlay — [GPL-3.0-only](LICENSE). Лицензии и уведомления upstream сохраняются. Перед любым распространением APK необходимо обеспечить предоставление полного соответствующего исходного кода и соблюдение лицензий, включая зависимости. Права на бренд и графику проверяются отдельно. Не использовать оригинальный логотип Telegram для публичного продукта.
