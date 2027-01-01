# Код Android

Здесь находятся классы VentryGram. [Скрипт подготовки](../prepare.sh) добавляет их в отдельную рабочую копию Telegram Android. Вносите изменения в этот репозиторий, иначе при следующей подготовке они потеряются.

| Раздел | С чего начать | Примеры проверок |
| --- | --- | --- |
| Ленты каналов | [VentryFeed](org/telegram/ventrygram/VentryFeed.java) и [LoadedDialogs](org/telegram/ventrygram/LoadedDialogs.java) | [Загрузка подписок](../tests/test_feed_loading.py) |
| Поиск настроек | [VentrySearch](org/telegram/ventrygram/VentrySearch.java) | [Переходы к настройкам](../tests/test_settings_routes.py) |
| Темы чатов | [VentryStudio](org/telegram/ventrygram/VentryStudio.java) | [Цвета и черновики](../tests/test_studio33.py) |
| Защита чатов | [VentryVault](org/telegram/ventrygram/VentryVault.java) | [Блокировка и смена аккаунта](../tests/test_vault20.py) |
| Обновления | [VentryRelease](org/telegram/ventrygram/VentryRelease.java) | [Версии и совместимость APK](../tests/test_ventry_release.py) |

[Сборка и запуск тестов](../docs/BUILD.md) · [Ресурсы интерфейса](../resources) · [Критерии приёмки](../quality/README.md)
