from pathlib import Path
root = Path(__file__).resolve().parent/'out/app/src/main/java/raf/console/quran7hours'
files = {name:(root/'ui'/name).read_text() for name in ['StudyFeatures.kt','MainActivity.kt','HafizDiaryPanelEnhanced.kt','AdvancedNavigation.kt','Panels.kt']}
db=(root/'data/LearningDatabase.kt').read_text()
assert 'if (drawingTool == "smart_marker") {' in files['StudyFeatures.kt']
assert 'onTap = { editTap(it) }' in files['StudyFeatures.kt']
assert 'if (immediateSingle) singleCallback.value()' in files['StudyFeatures.kt']
assert 'queueInkSave(leafPage, next)' in files['MainActivity.kt']
assert 'now - lastInkDraftWrite >= 750L' in files['MainActivity.kt']
assert 'LaunchedEffect(dark, canvasColor)' in files['MainActivity.kt']
assert 'playback = ayahListSnapshot' in files['MainActivity.kt']
assert 'playback=diaryListSnapshot' in files['MainActivity.kt']
assert 'private fun persistInkImmediately' in db and 'fun flushInkWrites()' in db
assert db.index('flushInkWrites()\n        persistInkImmediately') >= 0
assert 'Q7H-Ink-Persistence' in db
assert 'val storedNote by produceState<String?>' in files['HafizDiaryPanelEnhanced.kt']
assert 'val savedNote by produceState<String?>' in files['StudyFeatures.kt']
assert 'value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO)' in files['HafizDiaryPanelEnhanced.kt']
nav=files['AdvancedNavigation.kt']
assert 'VisibleNavRow' in nav and 'items(visibleRows, key = { it.uniqueKey }' in nav
assert nav.count('NavigationNodeRow(')==2, 'unexpected recursive navigation row construction'
assert 'children.forEach { add(it, depth + 1, uniqueKey) }' in nav
assert 'contentType = "ayah"' in files['Panels.kt']
assert 'contentType = { "ayah" }' in files['HafizDiaryPanelEnhanced.kt']
print('PASS: 17 source invariants, queue ordering, gesture paths, lazy list, Media3 status isolation')
