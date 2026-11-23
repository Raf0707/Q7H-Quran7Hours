"""Static invariants for Quran7Hours patch15; no Android SDK needed.

Run from the root of the unzipped patch or from its parent project.
Not a substitute for Android Gradle compilation/instrumented tests.
"""
from pathlib import Path
import sys
root=Path(__file__).resolve().parents[1]
def load(name):
    p=root / 'app/src/main/java/raf/console/quran7hours' / name
    assert p.is_file(), p
    return p.read_text(encoding='utf-8')
checks = {
    'Audio snapshots deduplicated': ('ui/MainActivity.kt', 'if (hadrSnapshot != nextHadr)' ),
    'Idle player poll relaxed': ('ui/MainActivity.kt', 'delay(if (playing) 800L else 1600L)'),
    'Ink prefetch lives on IO': ('ui/MainActivity.kt', 'prefetchedInk.putIfAbsent(candidate, learningDb.loadInk(candidate))'),
    'QPC layout LRU': ('ui/Q7HSmartAyahMarker.kt', 'private val layoutCache'),
    'QPC font face cache': ('data/Q7HPackedAssetStore.kt', 'private val faces'),
    'Canonical WebP first': ('data/MushafStore.kt', 'Q7HPackedAssetStore.contains(context, relative)'),
    'QPC warmup cancel': ('ui/QpcPreparedPages.kt', 'warmJob?.cancel()'),
    'QPC warmup after idle': ('ui/QpcPreparedPages.kt', 'delay(650L)'),
    'No paging commit': ('data/UserPreferences.kt', 'p.edit().putInt("page", next).apply()'),
    'Backup scheduling off UI': ('data/Q7HBackupScheduler.kt', 'private val enqueueScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)'),
    'Followup backup when edited during export': ('data/Q7HBackupScheduler.kt', 'ExistingWorkPolicy.APPEND_OR_REPLACE'),
    'Hadr checkpoint only forced commit': ('media/PlaybackService.kt', 'if (!force) {\n            editor.apply()'),
    'Hafiz scroll debounced': ('ui/HafizDiaryPanelEnhanced.kt','distinctUntilChanged().debounce(250L)'),
    'Legacy Hafiz scroll debounced': ('ui/StudyFeatures.kt','distinctUntilChanged().debounce(250L)'),
}
for label,(file,expr) in checks.items():
    assert expr in load(file), f'FAIL: {label}: {file}'
    print('PASS:',label)
# Regression-sensitive content after patch14 should still be present.
main=load('ui/MainActivity.kt')
for value in ('paletteTripleBefore','onDoubleSuperseded','onSmartPalette','readerTripleAction','Q7HSmartAyahV10.select'):
    assert value in main,value
print('PASS: patch14 triple-tap paths retained')
for path in root.rglob('*'):
    if path.is_file() and (('/app/build/' in str(path)) or ('app/src/main/assets/' in str(path))):
        raise AssertionError('Artifact must not include build data or shipped heavy assets: '+str(path))
print('PASS: no app/build or assets present in patch')
print('STATIC CHECKS OK — does not establish Kotlin/Android compilation.')
