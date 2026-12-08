# Sofi — архитектура (Этап 1)

MVVM + единый источник данных (Room). Один модуль `app`, разделение по пакетам (позже можно вынести в Gradle-модули).

| Пакет | Назначение | Статус |
|---|---|---|
| core | тема интерфейса (7 палитр), типографика, формы | готово |
| database | Room: notes, blocks, attachments | схема готова |
| notes | репозиторий, HomeViewModel, фильтры | готово |
| backgrounds | каталог 25 бумажных фонов + проверка контраста WCAG | готово |
| ui/home, ui/backgrounds, navigation | главный экран, библиотека бумаги, нижняя навигация | готово |
| editor | блочный редактор (абзацы, чек-листы, списки, цитаты, изображения…) | Этап 2 |
| media / recorder | Media3, камера, диктофон (foreground-сервис) | Этап 3 |
| folders, search, settings | папки, FTS-поиск, DataStore | Этап 2/4 |
| widgets | Glance / AppWidgetProvider | Этап 5 |
| backup | экспорт/импорт через SAF, WorkManager | Этап 6 |

## Модель данных
- `NoteEntity` — метаданные + `preview`/`searchText` для быстрого списка и поиска по содержимому.
- `BlockEntity` — упорядоченные блоки (`position`), тип, текст, JSON-спаны форматирования, `attachmentId`.
- `AttachmentEntity` — устойчивый UUID; файл лежит в `filesDir/attachments/<noteId>/<uuid>.<ext>`, имя для пользователя — отдельное поле `displayName`, поэтому переименование ничего не ломает. В БД только пути и метаданные, не BLOB.
- Тема интерфейса (`PaperPalette`) и фон заметки (`PaperBackground`, `NoteEntity.backgroundId`) — две независимые системы.

## Домашний экран / замена Discover
Заменить Google Discover на стандартном лаунчере Motorola из обычного приложения технически нельзя. Альтернативы (Этап 5): виджеты, Dashboard-экран, опциональный режим Launcher (`CATEGORY_HOME`), включаемый пользователем вручную.

## Сборка
Открыть папку `paper` в Android Studio (Ladybug+), дождаться Gradle Sync, Run на Moto G85. Gradle wrapper jar не включён — Studio скачает Gradle 8.9 по `gradle-wrapper.properties`.

## Этап 2: шаблоны, суммы, ссылки, мысли
- Блоки MONEY («название\nсумма») и TOTAL считаются в `editor/Money.kt`, схема базы не менялась.
- `templates/Templates.kt`: шаблоны создают заметку и цепочку папок (Покупки › Желаемое › Винил и т. д.).
- `ui/links`: ссылки из заметок по магазинам (Ещё → «Ссылки по магазинам»).
- `share/ShareActivity`: «Поделиться» из Shazam, Spotify и других приложений.
- `thoughts/`: автоопределение трека (NowPlaying), быстрая мысль (плитка и ярлык), БД версии 5.
