# Историческая матрица переноса настроек

Таблица фиксирует ранний этап разработки. Статус проверок VentryGram хранится в [журнале приёмки](feature-state.json). [Полный журнал портирования](https://github.com/lolokeksu09/VentryGram/blob/a268197fb1ed50a52d03fc9abcc869bed5d233ab/PORT_MATRIX.md) доступен в истории Git.

[Исходная матрица и критерии проверки](https://github.com/lolokeksu09/VentryGram/blob/f50217c39043d45d1187f4ba312a70c46994937d/quality/PORT_MATRIX.md) содержат ссылки на проверенные ревизии и подробные наблюдения.

- W = подключён исходный функциональный механизм, эквивалентность на устройстве не доказана; P = частично/смежный механизм; N = порт-реализация не найдена в проверенных файлах (нативный Android аналог может существовать); R = отложено для проверки допустимости/ограничений API. Ни один статус не означает физическую приёмку.
- Desktop использует общие QSettings, Android — SharedPreferences по Telegram user ID; изоляция аккаунтов сохранена намеренно. Значения по умолчанию ниже — Desktop, не утверждение о текущих значениях Android. ghostMode по умолчанию false, четыре зависимых флага читаются с fallback на master и OR с master.
- 40 ключей: W 4; P 33; N 0; R 3 (по 40 строкам параметров после Port 035). Нельзя интерпретировать как процент готовности всего клиента. Покрытие ключей сверено программно с исходным конструктором.

## Сообщения

| Ключ Desktop | Default | Статус |
|---|---|---|
| `showUnreadFilterButton` | true | W |
| `forwardWithoutAuthor` | true | P |
| `increaseMessageSelectLimit` | true | P |
| `showExactTime` | false | W |
| `spamFilterEnabled` | false | P |
| `filterSpamInSearch` | false | P |
| `spamKeywords` | empty | P |
| `currencyConverter` | false | P |
| `currencyConverterTargets` | USD,RUB,KZT | P |

## Приватность и безопасность

| Ключ Desktop | Default | Статус |
|---|---|---|
| `bypassRestrictedContent` | false | R |
| `quickMassDeleteMyMessages` | false | P |
| `hideMessagesFromBlocked` | false | P |
| `hidePhoneNumberInSettings` | false | P |

## Модерация чатов

| Ключ Desktop | Default | Статус |
|---|---|---|
| `searchUserMessagesInChat` | true | P |
| `quickBanInRequests` | false | P |
| `massJoinRequests` | true | P |
| `massBanSelectedMessages` | true | P |
| `showNewbieBadge` | false | P |
| `newbiePeriodDays` | 90 | P |

## Профиль и информация

| Ключ Desktop | Default | Статус |
|---|---|---|
| `showProfileDetails` | true | W |
| `disableStories` | false | P |
| `autoRefreshChannelSubscribers` | true | P |

## Скрытие пользователей

| Ключ Desktop | Default | Статус |
|---|---|---|
| `hiddenUsersEnabled` | true | P |
| `hiddenUsersRaw` | empty | P |
| `fullHiddenUsersEnabled` | true | P |
| `fullHiddenUsersRaw` | empty | P |

## Внешний вид

| Ключ Desktop | Default | Статус |
|---|---|---|
| `compactChatList` | false | P |
| `disableReactionAnimations` | false | P |

## Медиа

| Ключ Desktop | Default | Статус |
|---|---|---|
| `alwaysZoomMediaToScreen` | true | P |
| `videoVolumeWheel` | false | W |
| `sendMediaHighQuality` | false | P |
| `showMediaResolution` | false | P |
| `fullscreenMediaSelection` | false | P |
| `expandMediaSendDialog` | false | P |

## Режим невидимки

| Ключ Desktop | Default | Статус |
|---|---|---|
| `ghostMode` | false | R |
| `ghostHideOnline` | ghostMode | P |
| `ghostMarkRead` | ghostMode | R |
| `hideTypingStatus` | ghostMode | P |
| `ghostHideStoriesView` | ghostMode | P |

## Режим стримера

| Ключ Desktop | Default | Статус |
|---|---|---|
| `streamerMode` | false | P |
