#!/usr/bin/env python3
"""Offline source consistency check for patch21; NOT an Android compilation."""
from pathlib import Path
import sys
p=Path(sys.argv[1] if len(sys.argv)>1 else '.')
r=p/'app/src/main/java/raf/console/quran7hours'
files=['ui/MainActivity.kt','ui/Panels.kt','ui/Q7HReaderFloatingPlayer.kt','ui/StudyFeatures.kt',
       'ui/QpcPreparedPages.kt','ui/Q7HReadingWindow.kt','media/PlaybackService.kt',
       'media/Q7HAyahStreamCache.kt','media/AudioConnection.kt','media/Q7HRangeState.kt',
       'media/ReciterRepository.kt','data/Q7HBackupScheduler.kt']
errors=[]
content={x:(r/x).read_text(encoding='utf-8') if (r/x).is_file() else '' for x in files}
for x,s in content.items():
    if not s: errors.append(f'Missing: {x}')
checks={
 'Play/Pause value in model': ('ui/MainActivity.kt','val requested: Boolean = false'),
 'Media3 onEvents': ('ui/MainActivity.kt','override fun onEvents(player: Player, events: Player.Events)'),
 'Current-page only voice prefetch': ('ui/MainActivity.kt','reciter, current, emptyList(), emptyList(), context.applicationContext'),
 'No blocking audio-index gate': ('ui/MainActivity.kt','playbackCacheReady',False),
 'Original cache bounded': ('media/Q7HAyahStreamCache.kt','LeastRecentlyUsedCacheEvictor(CAPACITY)'),
 'No cross-thread seek listener': ('media/PlaybackService.kt','seekPrefsListener',False),
 'No unused chooser referenced by panels': ('ui/Panels.kt','Q7HReciterChooser',False),
 'No unused chooser referenced by floating UI': ('ui/Q7HReaderFloatingPlayer.kt','Q7HReciterChooser',False),
 'QPC radius bound': ('ui/Q7HReadingWindow.kt','radius(lowRam: Boolean)'),
 'QPC cancellation': ('ui/QpcPreparedPages.kt','fun cancelWarmup()'),
 'Default player snapshots': ('ui/MainActivity.kt','PlaybackSnapshot('),
 'Backup manager unchanged': ('data/Q7HBackupScheduler.kt','fun requestSnapshot(context: Context)'),
}
for label, tup in checks.items():
    filename,term,*option=tup
    should=option[0] if option else True
    found=term in content[filename]
    if found!=should: errors.append(f'{label}: expected {should}, got {found}')
if errors:
    print('FAILED:\n'+'\n'.join(errors)); sys.exit(1)
print('PASS:',len(files),'source files,',len(checks),'source contracts')
print('WARNING: this does not replace Gradle compileDebugKotlin')
