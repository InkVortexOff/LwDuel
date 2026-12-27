# LwDuel

[![Paper](https://img.shields.io/badge/Paper-1.21-2f6fb3?style=flat-square)](https://papermc.io/)
![Minecraft](https://img.shields.io/badge/Minecraft-1.21-3fa34d?style=flat-square)
![Java](https://img.shields.io/badge/Java-21-orange?style=flat-square)
![Version](https://img.shields.io/badge/version-1.0.0-blue?style=flat-square)

Paper 1.21.4 duel plugin with arenas, queues, GUI and SQLite statistics.

[Скачать последний релиз](https://github.com/InkVortexOff/LwDuel/releases/latest) · [Все релизы](https://github.com/InkVortexOff/LwDuel/releases) · [Сообщить о проблеме](https://github.com/InkVortexOff/LwDuel/issues)

## Возможности

- **Paper 1.21.4 duel plugin with arenas, queues, GUI and SQLite statistics.**
- Команда `/duel` — Управление дуэлями
- Гибкая конфигурация (`config.yml`): разделы `prefix`, `countdown-seconds`, `challenge-expire-seconds`, `queue-broadcast`, `post-duel`, `elo`, `duel-bans`, `death-messages`, `gui`, `arenas`, `messages`.

## Команды

| Команда | Описание |
| --- | --- |
| `/duel` | Управление дуэлями · `/duel` |

## Права

| Право | Назначение |
| --- | --- |
| `lwduel.player` | Базовые права игрока LwDuel |
| `lwduel.player.gui` | Открытие меню выбора арены |
| `lwduel.player.challenge` | Отправка вызова на дуэль |
| `lwduel.player.accept` | Принятие вызова на дуэль |
| `lwduel.player.deny` | Отклонение вызова на дуэль |
| `lwduel.player.leave` | Выход из дуэли или очереди |
| `lwduel.player.stats` | Просмотр статистики дуэлей |
| `lwduel.admin` | Полный доступ к административным командам LwDuel |

## Установка

1. Скачайте `LwDuel-1.0.0.jar` со страницы релизов.
2. Положите jar в папку `plugins/` сервера Paper.
3. Запустите сервер — конфигурация появится в `plugins/LwDuel/config.yml`.

## Сборка из исходников

```bash
mvn clean package
```

## Автор

Разработано студией **InkVortexOff**.

## Лицензия

MIT — см. файл [LICENSE](LICENSE).
