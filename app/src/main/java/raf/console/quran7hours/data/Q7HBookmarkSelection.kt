package raf.console.quran7hours.data

/** Empty selection means all. Multiple choices use OR; retain all marks of each matching target. */
internal fun q7hMatchesBookmarkFilter(assigned: Iterable<Long>, selected: Set<Long>): Boolean =
    selected.isEmpty() || assigned.any { it in selected }

internal fun q7hPageBookmarkGroups(bookmarks: List<LearningBookmark>, selected: Set<Long>,
    descending: Boolean): List<List<LearningBookmark>> {
    val rows = bookmarks.groupBy { it.page }.values.filter { marks ->
        q7hMatchesBookmarkFilter(marks.map { it.typeId }, selected)
    }.sortedBy { it.first().page }
    return if (descending) rows.asReversed() else rows
}

internal fun q7hPrimaryBookmarkId(assigned: Iterable<Long>, preferred: Long): Long? =
    if (preferred in assigned) preferred else assigned.minOrNull()

/** Presentation order only: do not renumber Room records or alter their identities. */
internal fun q7hOrderedBookmarkTypes(types: List<BookmarkType>): List<BookmarkType> =
    types.sortedWith(compareBy<BookmarkType> { if (it.icon == "bookmark") 0 else 1 }.thenBy { it.id })
