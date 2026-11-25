package raf.console.quran7hours.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp

/** Stable keys saved to Room; never store implementation-specific Kotlin class names. */
internal data class Q7HBookmarkIconEntry(
    val key: String, val label: String, val category: String, val provider: () -> ImageVector
) {
    // Material vector is initialized on demand, never all 188 at application start.
    val vector: ImageVector get() = provider()
}

/** Searchable, curated Material Icons Extended catalogue. */
internal object Q7HBookmarkIconCatalog {
    // Outline of two raised hands, traced from the supplied reference; transparent background.
    private val duaHands: ImageVector by lazy {
        ImageVector.Builder("DuaHands", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(1.985f, 7.750f)
                lineTo(1.838f, 8.132f)
                lineTo(1.632f, 10.809f)
                lineTo(1.279f, 13.809f)
                lineTo(1.015f, 15.574f)
                lineTo(1.015f, 16.015f)
                lineTo(1.279f, 16.868f)
                lineTo(1.838f, 17.985f)
                lineTo(3.368f, 20.397f)
                lineTo(3.897f, 20.074f)
                lineTo(3.897f, 20.015f)
                lineTo(3.044f, 18.750f)
                lineTo(2.279f, 17.456f)
                lineTo(1.868f, 16.632f)
                lineTo(1.632f, 15.897f)
                lineTo(2.250f, 11.103f)
                lineTo(2.368f, 8.956f)
                lineTo(2.515f, 8.191f)
                lineTo(2.750f, 7.926f)
                lineTo(3.074f, 8.015f)
                lineTo(3.485f, 8.456f)
                lineTo(3.750f, 9.221f)
                lineTo(3.956f, 10.397f)
                lineTo(4.162f, 12.868f)
                lineTo(4.162f, 13.809f)
                lineTo(4.103f, 14.279f)
                lineTo(4.162f, 14.338f)
                lineTo(4.368f, 14.279f)
                lineTo(4.750f, 14.309f)
                lineTo(5.191f, 14.426f)
                lineTo(5.721f, 14.691f)
                lineTo(6.338f, 15.162f)
                lineTo(5.926f, 14.750f)
                lineTo(5.426f, 14.397f)
                lineTo(4.868f, 14.162f)
                lineTo(4.338f, 14.074f)
                lineTo(4.456f, 12.691f)
                lineTo(4.456f, 11.015f)
                lineTo(4.221f, 9.074f)
                lineTo(4.485f, 8.750f)
                lineTo(5.250f, 7.426f)
                lineTo(6.456f, 5.603f)
                lineTo(7.044f, 4.838f)
                lineTo(7.632f, 4.250f)
                lineTo(7.956f, 4.074f)
                lineTo(8.279f, 4.103f)
                lineTo(8.397f, 4.221f)
                lineTo(8.456f, 4.397f)
                lineTo(8.426f, 4.985f)
                lineTo(8.221f, 5.868f)
                lineTo(7.809f, 6.926f)
                lineTo(7.338f, 7.897f)
                lineTo(6.103f, 10.044f)
                lineTo(7.250f, 8.574f)
                lineTo(8.132f, 7.221f)
                lineTo(8.721f, 6.044f)
                lineTo(8.926f, 5.426f)
                lineTo(9.044f, 4.721f)
                lineTo(9.279f, 4.456f)
                lineTo(9.397f, 4.397f)
                lineTo(9.721f, 4.368f)
                lineTo(9.956f, 4.456f)
                lineTo(10.103f, 4.603f)
                lineTo(10.162f, 4.721f)
                lineTo(10.132f, 5.309f)
                lineTo(9.926f, 6.132f)
                lineTo(9.515f, 7.279f)
                lineTo(8.309f, 9.956f)
                lineTo(8.368f, 9.956f)
                lineTo(9.779f, 7.309f)
                lineTo(10.515f, 5.515f)
                lineTo(10.632f, 5.574f)
                lineTo(10.956f, 5.956f)
                lineTo(11.015f, 6.132f)
                lineTo(10.985f, 6.926f)
                lineTo(10.485f, 8.574f)
                lineTo(9.603f, 10.750f)
                lineTo(10.456f, 9.221f)
                lineTo(10.897f, 8.338f)
                lineTo(11.191f, 7.574f)
                lineTo(11.397f, 7.779f)
                lineTo(11.574f, 8.250f)
                lineTo(11.574f, 9.103f)
                lineTo(11.397f, 9.926f)
                lineTo(10.985f, 11.044f)
                lineTo(10.221f, 12.603f)
                lineTo(9.897f, 13.426f)
                lineTo(9.956f, 14.044f)
                lineTo(10.426f, 14.956f)
                lineTo(10.721f, 15.750f)
                lineTo(10.809f, 16.132f)
                lineTo(10.809f, 16.868f)
                lineTo(10.691f, 17.544f)
                lineTo(10.485f, 18.221f)
                lineTo(10.250f, 18.809f)
                lineTo(9.515f, 20.191f)
                lineTo(9.926f, 20.485f)
                lineTo(10.074f, 20.515f)
                lineTo(10.926f, 18.809f)
                lineTo(11.368f, 17.426f)
                lineTo(11.456f, 16.868f)
                lineTo(11.456f, 16.191f)
                lineTo(11.368f, 15.662f)
                lineTo(10.574f, 13.809f)
                lineTo(10.515f, 13.456f)
                lineTo(11.574f, 11.309f)
                lineTo(11.985f, 10.162f)
                lineTo(12.074f, 10.221f)
                lineTo(12.426f, 11.338f)
                lineTo(13.162f, 12.779f)
                lineTo(13.456f, 13.485f)
                lineTo(13.397f, 13.926f)
                lineTo(12.956f, 14.779f)
                lineTo(12.603f, 15.809f)
                lineTo(12.544f, 16.132f)
                lineTo(12.544f, 16.721f)
                lineTo(12.632f, 17.397f)
                lineTo(13.103f, 18.926f)
                lineTo(13.897f, 20.426f)
                lineTo(14.015f, 20.515f)
                lineTo(14.485f, 20.191f)
                lineTo(14.250f, 19.809f)
                lineTo(13.603f, 18.456f)
                lineTo(13.338f, 17.662f)
                lineTo(13.191f, 16.897f)
                lineTo(13.191f, 16.074f)
                lineTo(13.250f, 15.750f)
                lineTo(14.044f, 13.985f)
                lineTo(14.103f, 13.779f)
                lineTo(14.103f, 13.279f)
                lineTo(13.456f, 12.044f)
                lineTo(12.838f, 10.603f)
                lineTo(12.603f, 9.897f)
                lineTo(12.426f, 9.074f)
                lineTo(12.456f, 8.103f)
                lineTo(12.603f, 7.779f)
                lineTo(12.809f, 7.574f)
                lineTo(13.691f, 9.544f)
                lineTo(14.309f, 10.721f)
                lineTo(14.397f, 10.721f)
                lineTo(13.456f, 8.397f)
                lineTo(13.191f, 7.603f)
                lineTo(12.985f, 6.750f)
                lineTo(12.985f, 6.132f)
                lineTo(13.044f, 5.956f)
                lineTo(13.279f, 5.632f)
                lineTo(13.456f, 5.485f)
                lineTo(13.721f, 5.985f)
                lineTo(13.956f, 6.779f)
                lineTo(14.191f, 7.309f)
                lineTo(15.632f, 9.897f)
                lineTo(14.515f, 7.162f)
                lineTo(13.926f, 5.397f)
                lineTo(13.838f, 4.662f)
                lineTo(14.044f, 4.456f)
                lineTo(14.250f, 4.368f)
                lineTo(14.691f, 4.426f)
                lineTo(14.926f, 4.662f)
                lineTo(15.015f, 4.897f)
                lineTo(15.044f, 5.309f)
                lineTo(15.221f, 5.897f)
                lineTo(15.809f, 7.132f)
                lineTo(16.897f, 8.779f)
                lineTo(17.897f, 10.044f)
                lineTo(16.721f, 8.103f)
                lineTo(16.221f, 7.103f)
                lineTo(15.838f, 6.162f)
                lineTo(15.632f, 5.485f)
                lineTo(15.515f, 4.779f)
                lineTo(15.515f, 4.338f)
                lineTo(15.691f, 4.103f)
                lineTo(16.044f, 4.074f)
                lineTo(16.309f, 4.221f)
                lineTo(17.132f, 5.074f)
                lineTo(18.515f, 7.044f)
                lineTo(19.779f, 9.103f)
                lineTo(19.544f, 10.956f)
                lineTo(19.544f, 12.691f)
                lineTo(19.662f, 14.074f)
                lineTo(19.132f, 14.162f)
                lineTo(18.515f, 14.426f)
                lineTo(17.897f, 14.897f)
                lineTo(17.662f, 15.162f)
                lineTo(18.191f, 14.750f)
                lineTo(18.750f, 14.456f)
                lineTo(19.279f, 14.309f)
                lineTo(19.632f, 14.279f)
                lineTo(19.838f, 14.338f)
                lineTo(19.897f, 14.279f)
                lineTo(19.838f, 13.868f)
                lineTo(19.838f, 12.250f)
                lineTo(20.015f, 10.485f)
                lineTo(20.279f, 9.162f)
                lineTo(20.544f, 8.456f)
                lineTo(20.868f, 8.044f)
                lineTo(21.015f, 7.956f)
                lineTo(21.221f, 7.926f)
                lineTo(21.456f, 8.103f)
                lineTo(21.544f, 8.279f)
                lineTo(21.721f, 10.809f)
                lineTo(22.368f, 15.868f)
                lineTo(22.221f, 16.397f)
                lineTo(21.809f, 17.279f)
                lineTo(21.132f, 18.456f)
                lineTo(20.103f, 20.074f)
                lineTo(20.603f, 20.397f)
                lineTo(21.691f, 18.779f)
                lineTo(22.603f, 17.132f)
                lineTo(22.956f, 16.132f)
                lineTo(22.985f, 15.574f)
                lineTo(22.338f, 10.603f)
                lineTo(22.221f, 9.279f)
                lineTo(22.221f, 8.662f)
                lineTo(22.044f, 7.868f)
                lineTo(21.897f, 7.603f)
                lineTo(21.632f, 7.368f)
                lineTo(21.426f, 7.309f)
                lineTo(21.074f, 7.309f)
                lineTo(20.662f, 7.426f)
                lineTo(20.397f, 7.603f)
                lineTo(19.985f, 8.162f)
                lineTo(17.779f, 4.838f)
                lineTo(16.868f, 3.838f)
                lineTo(16.309f, 3.485f)
                lineTo(15.603f, 3.456f)
                lineTo(15.309f, 3.603f)
                lineTo(15.044f, 3.868f)
                lineTo(14.544f, 3.750f)
                lineTo(13.985f, 3.779f)
                lineTo(13.603f, 3.985f)
                lineTo(13.368f, 4.221f)
                lineTo(13.250f, 4.426f)
                lineTo(13.162f, 4.897f)
                lineTo(12.750f, 5.250f)
                lineTo(12.456f, 5.721f)
                lineTo(12.309f, 6.309f)
                lineTo(12.397f, 7.044f)
                lineTo(12.162f, 7.279f)
                lineTo(12.044f, 7.515f)
                lineTo(11.926f, 7.485f)
                lineTo(11.838f, 7.279f)
                lineTo(11.603f, 7.044f)
                lineTo(11.691f, 6.309f)
                lineTo(11.574f, 5.779f)
                lineTo(11.338f, 5.368f)
                lineTo(11.074f, 5.103f)
                lineTo(10.838f, 4.956f)
                lineTo(10.750f, 4.426f)
                lineTo(10.485f, 4.044f)
                lineTo(10.191f, 3.868f)
                lineTo(9.750f, 3.750f)
                lineTo(9.456f, 3.750f)
                lineTo(8.985f, 3.868f)
                lineTo(8.721f, 3.632f)
                lineTo(8.456f, 3.485f)
                lineTo(7.779f, 3.456f)
                lineTo(7.426f, 3.603f)
                lineTo(7.103f, 3.838f)
                lineTo(6.691f, 4.279f)
                lineTo(5.368f, 6.074f)
                lineTo(4.044f, 8.162f)
                lineTo(3.574f, 7.603f)
                lineTo(3.103f, 7.338f)
                lineTo(2.662f, 7.309f)
                lineTo(2.250f, 7.485f)
                close()
            }
        }.build()
    }
    val items: List<Q7HBookmarkIconEntry> = listOf(
        Q7HBookmarkIconEntry("dua_hands", "Дуа из Корана", "Закладки", { duaHands }),
        Q7HBookmarkIconEntry("bookmark", "Закладка", "Закладки", { Icons.Filled.Bookmark }),
        Q7HBookmarkIconEntry("bookmarks", "Несколько закладок", "Закладки", { Icons.Filled.Bookmarks }),
        Q7HBookmarkIconEntry("bookmark_add", "Добавить закладку", "Закладки", { Icons.Filled.BookmarkAdd }),
        Q7HBookmarkIconEntry("bookmark_added", "Сохранённая закладка", "Закладки", { Icons.Filled.BookmarkAdded }),
        Q7HBookmarkIconEntry("star", "Избранное", "Закладки", { Icons.Filled.Star }),
        Q7HBookmarkIconEntry("star_border", "Звезда контур", "Закладки", { Icons.Filled.StarBorder }),
        Q7HBookmarkIconEntry("favorite", "Любимое", "Закладки", { Icons.Filled.Favorite }),
        Q7HBookmarkIconEntry("favorite_border", "Сердце контур", "Закладки", { Icons.Filled.FavoriteBorder }),
        Q7HBookmarkIconEntry("flag", "Отметить", "Закладки", { Icons.Filled.Flag }),
        Q7HBookmarkIconEntry("outlined_flag", "Флаг контур", "Закладки", { Icons.Filled.OutlinedFlag }),
        Q7HBookmarkIconEntry("label", "Метка", "Закладки", { Icons.Filled.Label }),
        Q7HBookmarkIconEntry("local_offer", "Ярлык", "Закладки", { Icons.Filled.LocalOffer }),
        Q7HBookmarkIconEntry("push_pin", "Закрепить", "Закладки", { Icons.Filled.PushPin }),
        Q7HBookmarkIconEntry("check_circle", "Выполнено", "Закладки", { Icons.Filled.CheckCircle }),
        Q7HBookmarkIconEntry("check", "Галочка", "Закладки", { Icons.Filled.Check }),
        Q7HBookmarkIconEntry("done_all", "Всё прочитано", "Закладки", { Icons.Filled.DoneAll }),
        Q7HBookmarkIconEntry("task_alt", "Задача завершена", "Закладки", { Icons.Filled.TaskAlt }),
        Q7HBookmarkIconEntry("menu_book", "Читаю", "Чтение", { Icons.Filled.MenuBook }),
        Q7HBookmarkIconEntry("book", "Книга", "Чтение", { Icons.Filled.Book }),
        Q7HBookmarkIconEntry("auto_stories", "Истории", "Чтение", { Icons.Filled.AutoStories }),
        Q7HBookmarkIconEntry("library_books", "Библиотека книг", "Чтение", { Icons.Filled.LibraryBooks }),
        Q7HBookmarkIconEntry("local_library", "Читальный зал", "Чтение", { Icons.Filled.LocalLibrary }),
        Q7HBookmarkIconEntry("import_contacts", "Открытая книга", "Чтение", { Icons.Filled.ImportContacts }),
        Q7HBookmarkIconEntry("article", "Статья", "Чтение", { Icons.Filled.Article }),
        Q7HBookmarkIconEntry("description", "Документ", "Чтение", { Icons.Filled.Description }),
        Q7HBookmarkIconEntry("chrome_reader_mode", "Режим чтения", "Чтение", { Icons.Filled.ChromeReaderMode }),
        Q7HBookmarkIconEntry("history_edu", "История и обучение", "Чтение", { Icons.Filled.HistoryEdu }),
        Q7HBookmarkIconEntry("school", "Учёба", "Обучение", { Icons.Filled.School }),
        Q7HBookmarkIconEntry("psychology", "Размышление", "Обучение", { Icons.Filled.Psychology }),
        Q7HBookmarkIconEntry("psychology_alt", "Вопросы знания", "Обучение", { Icons.Filled.PsychologyAlt }),
        Q7HBookmarkIconEntry("lightbulb", "Идея", "Обучение", { Icons.Filled.Lightbulb }),
        Q7HBookmarkIconEntry("emoji_objects", "Озарение", "Обучение", { Icons.Filled.EmojiObjects }),
        Q7HBookmarkIconEntry("tips_and_updates", "Полезная мысль", "Обучение", { Icons.Filled.TipsAndUpdates }),
        Q7HBookmarkIconEntry("science", "Наука", "Обучение", { Icons.Filled.Science }),
        Q7HBookmarkIconEntry("calculate", "Подсчёт", "Обучение", { Icons.Filled.Calculate }),
        Q7HBookmarkIconEntry("functions", "Формулы", "Обучение", { Icons.Filled.Functions }),
        Q7HBookmarkIconEntry("translate", "Перевод", "Обучение", { Icons.Filled.Translate }),
        Q7HBookmarkIconEntry("language", "Языки", "Обучение", { Icons.Filled.Language }),
        Q7HBookmarkIconEntry("quiz", "Викторина", "Обучение", { Icons.Filled.Quiz }),
        Q7HBookmarkIconEntry("help", "Вопрос", "Обучение", { Icons.Filled.Help }),
        Q7HBookmarkIconEntry("help_outline", "Вопрос контур", "Обучение", { Icons.Filled.HelpOutline }),
        Q7HBookmarkIconEntry("question_answer", "Вопрос и ответ", "Обучение", { Icons.Filled.QuestionAnswer }),
        Q7HBookmarkIconEntry("fact_check", "Проверка знаний", "Обучение", { Icons.Filled.FactCheck }),
        Q7HBookmarkIconEntry("checklist", "Контрольный список", "Обучение", { Icons.Filled.Checklist }),
        Q7HBookmarkIconEntry("rule", "Правила", "Обучение", { Icons.Filled.Rule }),
        Q7HBookmarkIconEntry("assignment", "Задание", "Обучение", { Icons.Filled.Assignment }),
        Q7HBookmarkIconEntry("assignment_turned_in", "Сдано", "Обучение", { Icons.Filled.AssignmentTurnedIn }),
        Q7HBookmarkIconEntry("insights", "Выводы", "Обучение", { Icons.Filled.Insights }),
        Q7HBookmarkIconEntry("analytics", "Аналитика", "Обучение", { Icons.Filled.Analytics }),
        Q7HBookmarkIconEntry("search", "Поиск", "Обучение", { Icons.Filled.Search }),
        Q7HBookmarkIconEntry("manage_search", "Поиск по тексту", "Обучение", { Icons.Filled.ManageSearch }),
        Q7HBookmarkIconEntry("visibility", "Просмотр", "Обучение", { Icons.Filled.Visibility }),
        Q7HBookmarkIconEntry("explore", "Исследую", "Обучение", { Icons.Filled.Explore }),
        Q7HBookmarkIconEntry("headphones", "Слушаю", "Аудио", { Icons.Filled.Headphones }),
        Q7HBookmarkIconEntry("headset", "Гарнитура", "Аудио", { Icons.Filled.Headset }),
        Q7HBookmarkIconEntry("music_note", "Музыка и звук", "Аудио", { Icons.Filled.MusicNote }),
        Q7HBookmarkIconEntry("volume_up", "Громкость", "Аудио", { Icons.Filled.VolumeUp }),
        Q7HBookmarkIconEntry("record_voice_over", "Чтец", "Аудио", { Icons.Filled.RecordVoiceOver }),
        Q7HBookmarkIconEntry("mic", "Микрофон", "Аудио", { Icons.Filled.Mic }),
        Q7HBookmarkIconEntry("hearing", "Слушать внимательно", "Аудио", { Icons.Filled.Hearing }),
        Q7HBookmarkIconEntry("play_arrow", "Воспроизведение", "Аудио", { Icons.Filled.PlayArrow }),
        Q7HBookmarkIconEntry("play_circle", "Слушать", "Аудио", { Icons.Filled.PlayCircle }),
        Q7HBookmarkIconEntry("pause_circle", "Пауза", "Аудио", { Icons.Filled.PauseCircle }),
        Q7HBookmarkIconEntry("stop_circle", "Стоп", "Аудио", { Icons.Filled.StopCircle }),
        Q7HBookmarkIconEntry("skip_next", "Следующее", "Аудио", { Icons.Filled.SkipNext }),
        Q7HBookmarkIconEntry("skip_previous", "Предыдущее", "Аудио", { Icons.Filled.SkipPrevious }),
        Q7HBookmarkIconEntry("repeat", "Повторение", "Аудио", { Icons.Filled.Repeat }),
        Q7HBookmarkIconEntry("repeat_one", "Повторить один", "Аудио", { Icons.Filled.RepeatOne }),
        Q7HBookmarkIconEntry("loop", "Цикл", "Аудио", { Icons.Filled.Loop }),
        Q7HBookmarkIconEntry("replay", "Прослушать вновь", "Аудио", { Icons.Filled.Replay }),
        Q7HBookmarkIconEntry("speed", "Темп", "Аудио", { Icons.Filled.Speed }),
        Q7HBookmarkIconEntry("audiotrack", "Аудиозапись", "Аудио", { Icons.Filled.Audiotrack }),
        Q7HBookmarkIconEntry("event", "Событие", "Планирование", { Icons.Filled.Event }),
        Q7HBookmarkIconEntry("today", "Сегодня", "Планирование", { Icons.Filled.Today }),
        Q7HBookmarkIconEntry("calendar_today", "День календаря", "Планирование", { Icons.Filled.CalendarToday }),
        Q7HBookmarkIconEntry("calendar_month", "Месяц", "Планирование", { Icons.Filled.CalendarMonth }),
        Q7HBookmarkIconEntry("date_range", "Период", "Планирование", { Icons.Filled.DateRange }),
        Q7HBookmarkIconEntry("schedule", "Расписание", "Планирование", { Icons.Filled.Schedule }),
        Q7HBookmarkIconEntry("access_time", "Время", "Планирование", { Icons.Filled.AccessTime }),
        Q7HBookmarkIconEntry("alarm", "Будильник", "Планирование", { Icons.Filled.Alarm }),
        Q7HBookmarkIconEntry("alarm_on", "Напоминание", "Планирование", { Icons.Filled.AlarmOn }),
        Q7HBookmarkIconEntry("timer", "Таймер", "Планирование", { Icons.Filled.Timer }),
        Q7HBookmarkIconEntry("hourglass_empty", "Ожидание", "Планирование", { Icons.Filled.HourglassEmpty }),
        Q7HBookmarkIconEntry("update", "Обновление", "Планирование", { Icons.Filled.Update }),
        Q7HBookmarkIconEntry("history", "История", "Планирование", { Icons.Filled.History }),
        Q7HBookmarkIconEntry("refresh", "Обновить", "Планирование", { Icons.Filled.Refresh }),
        Q7HBookmarkIconEntry("autorenew", "Регулярно", "Планирование", { Icons.Filled.Autorenew }),
        Q7HBookmarkIconEntry("sync", "Синхронизация", "Планирование", { Icons.Filled.Sync }),
        Q7HBookmarkIconEntry("edit", "Изменить", "Заметки", { Icons.Filled.Edit }),
        Q7HBookmarkIconEntry("create", "Написать", "Заметки", { Icons.Filled.Create }),
        Q7HBookmarkIconEntry("note", "Заметка", "Заметки", { Icons.Filled.Note }),
        Q7HBookmarkIconEntry("notes", "Конспект", "Заметки", { Icons.Filled.Notes }),
        Q7HBookmarkIconEntry("note_add", "Добавить заметку", "Заметки", { Icons.Filled.NoteAdd }),
        Q7HBookmarkIconEntry("sticky_note_2", "Листок", "Заметки", { Icons.Filled.StickyNote2 }),
        Q7HBookmarkIconEntry("text_snippet", "Текстовый фрагмент", "Заметки", { Icons.Filled.TextSnippet }),
        Q7HBookmarkIconEntry("speaker_notes", "Заметки к выступлению", "Заметки", { Icons.Filled.SpeakerNotes }),
        Q7HBookmarkIconEntry("format_quote", "Цитата", "Заметки", { Icons.Filled.FormatQuote }),
        Q7HBookmarkIconEntry("comment", "Комментарий", "Заметки", { Icons.Filled.Comment }),
        Q7HBookmarkIconEntry("chat", "Обсуждение", "Заметки", { Icons.Filled.Chat }),
        Q7HBookmarkIconEntry("forum", "Диалог", "Заметки", { Icons.Filled.Forum }),
        Q7HBookmarkIconEntry("draw", "Рисование", "Заметки", { Icons.Filled.Draw }),
        Q7HBookmarkIconEntry("brush", "Кисть", "Заметки", { Icons.Filled.Brush }),
        Q7HBookmarkIconEntry("palette", "Цвета", "Заметки", { Icons.Filled.Palette }),
        Q7HBookmarkIconEntry("color_lens", "Палитра красок", "Заметки", { Icons.Filled.ColorLens }),
        Q7HBookmarkIconEntry("image", "Изображение", "Заметки", { Icons.Filled.Image }),
        Q7HBookmarkIconEntry("photo", "Фото", "Заметки", { Icons.Filled.Photo }),
        Q7HBookmarkIconEntry("camera_alt", "Фотоаппарат", "Заметки", { Icons.Filled.CameraAlt }),
        Q7HBookmarkIconEntry("attach_file", "Вложение", "Заметки", { Icons.Filled.AttachFile }),
        Q7HBookmarkIconEntry("link", "Ссылка", "Заметки", { Icons.Filled.Link }),
        Q7HBookmarkIconEntry("share", "Поделиться", "Заметки", { Icons.Filled.Share }),
        Q7HBookmarkIconEntry("folder", "Папка", "Работа", { Icons.Filled.Folder }),
        Q7HBookmarkIconEntry("folder_open", "Открытая папка", "Работа", { Icons.Filled.FolderOpen }),
        Q7HBookmarkIconEntry("archive", "Архив", "Работа", { Icons.Filled.Archive }),
        Q7HBookmarkIconEntry("inventory_2", "Материалы", "Работа", { Icons.Filled.Inventory2 }),
        Q7HBookmarkIconEntry("list", "Список", "Работа", { Icons.Filled.List }),
        Q7HBookmarkIconEntry("list_alt", "План работ", "Работа", { Icons.Filled.ListAlt }),
        Q7HBookmarkIconEntry("view_list", "Перечень", "Работа", { Icons.Filled.ViewList }),
        Q7HBookmarkIconEntry("dashboard", "Панель", "Работа", { Icons.Filled.Dashboard }),
        Q7HBookmarkIconEntry("apps", "Приложения", "Работа", { Icons.Filled.Apps }),
        Q7HBookmarkIconEntry("widgets", "Виджеты", "Работа", { Icons.Filled.Widgets }),
        Q7HBookmarkIconEntry("extension", "Модуль", "Работа", { Icons.Filled.Extension }),
        Q7HBookmarkIconEntry("settings", "Настройки", "Работа", { Icons.Filled.Settings }),
        Q7HBookmarkIconEntry("tune", "Регулировка", "Работа", { Icons.Filled.Tune }),
        Q7HBookmarkIconEntry("build", "Ремонт", "Работа", { Icons.Filled.Build }),
        Q7HBookmarkIconEntry("construction", "Строительство", "Работа", { Icons.Filled.Construction }),
        Q7HBookmarkIconEntry("code", "Программирование", "Работа", { Icons.Filled.Code }),
        Q7HBookmarkIconEntry("terminal", "Терминал", "Работа", { Icons.Filled.Terminal }),
        Q7HBookmarkIconEntry("computer", "Компьютер", "Работа", { Icons.Filled.Computer }),
        Q7HBookmarkIconEntry("phone_android", "Android", "Работа", { Icons.Filled.PhoneAndroid }),
        Q7HBookmarkIconEntry("cloud", "Облако", "Работа", { Icons.Filled.Cloud }),
        Q7HBookmarkIconEntry("cloud_download", "Скачать", "Работа", { Icons.Filled.CloudDownload }),
        Q7HBookmarkIconEntry("cloud_upload", "Загрузить", "Работа", { Icons.Filled.CloudUpload }),
        Q7HBookmarkIconEntry("save", "Сохранить", "Работа", { Icons.Filled.Save }),
        Q7HBookmarkIconEntry("file_download", "Сохранить файл", "Работа", { Icons.Filled.FileDownload }),
        Q7HBookmarkIconEntry("file_upload", "Загрузить файл", "Работа", { Icons.Filled.FileUpload }),
        Q7HBookmarkIconEntry("lock", "Защита", "Работа", { Icons.Filled.Lock }),
        Q7HBookmarkIconEntry("security", "Безопасность", "Работа", { Icons.Filled.Security }),
        Q7HBookmarkIconEntry("verified_user", "Проверено", "Работа", { Icons.Filled.VerifiedUser }),
        Q7HBookmarkIconEntry("person", "Человек", "Люди", { Icons.Filled.Person }),
        Q7HBookmarkIconEntry("people", "Люди", "Люди", { Icons.Filled.People }),
        Q7HBookmarkIconEntry("groups", "Сообщество", "Люди", { Icons.Filled.Groups }),
        Q7HBookmarkIconEntry("group", "Группа", "Люди", { Icons.Filled.Group }),
        Q7HBookmarkIconEntry("person_add", "Добавить человека", "Люди", { Icons.Filled.PersonAdd }),
        Q7HBookmarkIconEntry("face", "Лицо", "Люди", { Icons.Filled.Face }),
        Q7HBookmarkIconEntry("sentiment_satisfied", "Радость", "Люди", { Icons.Filled.SentimentSatisfied }),
        Q7HBookmarkIconEntry("mood", "Настроение", "Люди", { Icons.Filled.Mood }),
        Q7HBookmarkIconEntry("emoji_emotions", "Эмоции", "Люди", { Icons.Filled.EmojiEmotions }),
        Q7HBookmarkIconEntry("volunteer_activism", "Помощь", "Люди", { Icons.Filled.VolunteerActivism }),
        Q7HBookmarkIconEntry("handshake", "Согласие", "Люди", { Icons.Filled.Handshake }),
        Q7HBookmarkIconEntry("thumb_up", "Одобрение", "Люди", { Icons.Filled.ThumbUp }),
        Q7HBookmarkIconEntry("celebration", "Праздник", "Люди", { Icons.Filled.Celebration }),
        Q7HBookmarkIconEntry("home", "Дом", "Жизнь", { Icons.Filled.Home }),
        Q7HBookmarkIconEntry("work", "Работа", "Жизнь", { Icons.Filled.Work }),
        Q7HBookmarkIconEntry("self_improvement", "Саморазвитие", "Жизнь", { Icons.Filled.SelfImprovement }),
        Q7HBookmarkIconEntry("fitness_center", "Тренировка", "Жизнь", { Icons.Filled.FitnessCenter }),
        Q7HBookmarkIconEntry("directions_walk", "Прогулка", "Жизнь", { Icons.Filled.DirectionsWalk }),
        Q7HBookmarkIconEntry("health_and_safety", "Здоровье", "Жизнь", { Icons.Filled.HealthAndSafety }),
        Q7HBookmarkIconEntry("healing", "Исцеление", "Жизнь", { Icons.Filled.Healing }),
        Q7HBookmarkIconEntry("spa", "Спокойствие", "Жизнь", { Icons.Filled.Spa }),
        Q7HBookmarkIconEntry("local_florist", "Цветок", "Жизнь", { Icons.Filled.LocalFlorist }),
        Q7HBookmarkIconEntry("eco", "Экология", "Жизнь", { Icons.Filled.Eco }),
        Q7HBookmarkIconEntry("forest", "Лес", "Жизнь", { Icons.Filled.Forest }),
        Q7HBookmarkIconEntry("nature", "Природа", "Жизнь", { Icons.Filled.Nature }),
        Q7HBookmarkIconEntry("park", "Парк", "Жизнь", { Icons.Filled.Park }),
        Q7HBookmarkIconEntry("pets", "Животные", "Жизнь", { Icons.Filled.Pets }),
        Q7HBookmarkIconEntry("wb_sunny", "Солнце", "Жизнь", { Icons.Filled.WbSunny }),
        Q7HBookmarkIconEntry("bedtime", "Перед сном", "Жизнь", { Icons.Filled.Bedtime }),
        Q7HBookmarkIconEntry("dark_mode", "Ночь", "Жизнь", { Icons.Filled.DarkMode }),
        Q7HBookmarkIconEntry("light_mode", "День", "Жизнь", { Icons.Filled.LightMode }),
        Q7HBookmarkIconEntry("water_drop", "Вода", "Жизнь", { Icons.Filled.WaterDrop }),
        Q7HBookmarkIconEntry("whatshot", "Огонь", "Жизнь", { Icons.Filled.Whatshot }),
        Q7HBookmarkIconEntry("ac_unit", "Снег", "Жизнь", { Icons.Filled.AcUnit }),
        Q7HBookmarkIconEntry("flight", "Полёт", "Жизнь", { Icons.Filled.Flight }),
        Q7HBookmarkIconEntry("directions_car", "Поездка", "Жизнь", { Icons.Filled.DirectionsCar }),
        Q7HBookmarkIconEntry("train", "Поезд", "Жизнь", { Icons.Filled.Train }),
        Q7HBookmarkIconEntry("hiking", "Поход", "Жизнь", { Icons.Filled.Hiking }),
        Q7HBookmarkIconEntry("shopping_cart", "Покупки", "Жизнь", { Icons.Filled.ShoppingCart }),
        Q7HBookmarkIconEntry("store", "Магазин", "Жизнь", { Icons.Filled.Store }),
        Q7HBookmarkIconEntry("payments", "Платёж", "Жизнь", { Icons.Filled.Payments }),
        Q7HBookmarkIconEntry("savings", "Накопления", "Жизнь", { Icons.Filled.Savings }),
        Q7HBookmarkIconEntry("account_balance", "Банк", "Жизнь", { Icons.Filled.AccountBalance }),
        Q7HBookmarkIconEntry("receipt_long", "Чек", "Жизнь", { Icons.Filled.ReceiptLong }),
        Q7HBookmarkIconEntry("credit_card", "Карта", "Жизнь", { Icons.Filled.CreditCard }),
        Q7HBookmarkIconEntry("bar_chart", "График", "Аналитика", { Icons.Filled.BarChart }),
        Q7HBookmarkIconEntry("pie_chart", "Круговая диаграмма", "Аналитика", { Icons.Filled.PieChart }),
        Q7HBookmarkIconEntry("show_chart", "Рост", "Аналитика", { Icons.Filled.ShowChart }),
        Q7HBookmarkIconEntry("trending_up", "Прогресс", "Аналитика", { Icons.Filled.TrendingUp }),
        Q7HBookmarkIconEntry("rocket_launch", "Запуск", "Аналитика", { Icons.Filled.RocketLaunch })
    )
    private val indexed = items.associateBy { it.key }
    fun vector(key: String): ImageVector = indexed[key]?.vector ?: Icons.Filled.Bookmark
    fun name(key: String): String = indexed[key]?.label ?: "Закладка"
    fun find(query: String): List<Q7HBookmarkIconEntry> {
        val q = query.trim().lowercase(java.util.Locale.ROOT)
        return if (q.isEmpty()) items else items.filter {
            it.label.lowercase(java.util.Locale.ROOT).contains(q) ||
                it.key.lowercase(java.util.Locale.ROOT).contains(q) ||
                it.category.lowercase(java.util.Locale.ROOT).contains(q)
        }
    }
}
