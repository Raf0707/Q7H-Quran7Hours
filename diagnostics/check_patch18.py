"""Static source invariants for Q7H patch18; run: py -3 diagnostics/check_patch18.py"""
from pathlib import Path
root = Path(__file__).resolve().parents[1] / 'app' / 'src' / 'main' / 'java' / 'raf' / 'console' / 'quran7hours'
checks = {
    'ui/MainActivity.kt': [
        'Q7HReaderStartup', 'withContext(Dispatchers.IO)', 'database.migrateLegacyBookmarks()',
        'database.inkColors()', 'val currentInkLoaded = rememberUpdatedState',
        'learningDb.queueInkSave(', 'fun writeLearningData('],
    'data/LearningDatabase.kt': ['fun graphicPageCounts()', 'inkPageSummaries()',
                                  'val frozen = strokes.toList()', 'private fun drainQueuedInk()'],
    'data/LearningRoom.kt': ['suspend fun inkPageSummaries()', 'SELECT page, strokes_json'],
    'ui/Q7HNotesTabs.kt': ['db.graphicPageCounts()'],
    'ui/Q7HAyahActions.kt': ['database.typesSnapshot()', 'Q7HNavigationCatalogCache.source('],
    'ui/Q7HReaderPatch.kt': ['if (expanded) types = withContext(Dispatchers.IO)'],
    'ui/IstiazaBasmalaCard.kt': ['produceState<OfflinePrefaceArticle?>'],
    'data/Q7HNavigationCatalogCache.kt': ['suspend fun v4(', 'suspend fun source(']
}
for rel, phrases in checks.items():
    code = (root / rel).read_text(encoding='utf-8')
    for phrase in phrases:
        assert phrase in code, f'{rel}: missing {phrase}'
assert 'db.loadInk(page)' not in (root / 'ui/Q7HNotesTabs.kt').read_text()
assert 'mutableStateOf(if(expanded) database.types()' not in (root/'ui/Q7HReaderPatch.kt').read_text()
print(f'PASS: {sum(map(len,checks.values())) + 2} source invariants, {len(checks)} components')
