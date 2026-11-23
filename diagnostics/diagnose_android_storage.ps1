# Read-only storage diagnosis. Requires adb in PATH and a debuggable APK.
$ErrorActionPreference = 'Continue'
$package = 'raf.console.quran7hours'
$adb = Get-Command adb -ErrorAction SilentlyContinue
if (-not $adb) {
    Write-Host 'ADB was not found. Run Android Studio SDK\platform-tools\adb.exe or add it to PATH.' -ForegroundColor Yellow
    exit 1
}
Write-Host 'Connected devices:'
& $adb.Source devices
Write-Host "`nApp package storage report (KiB):"
$paths = @(
    'files/q7h_resources',
    'files/q7h_resources/assets-v3/.q7h_packs',
    'files/q7h_resources/assets-v3/quran/quran_7_hours.mp3',
    'files/q7h_resources/assets-v3/quran/quran_7_hours.mp3.part01',
    'files/.q7h_assets_v3_work',
    'files/.q7h_import_pending.zip',
    'files/.q7h_backup_rollback',
    'cache/q7h_compact_font_cache',
    'cache/q7h_night_qpc'
)
foreach ($p in $paths) {
    Write-Host "--- $p"
    & $adb.Source shell run-as $package du -sk $p 2>$null
}
Write-Host "`nCompressed resource vault files:"
& $adb.Source shell run-as $package ls -l files/q7h_resources/assets-v3/.q7h_packs 2>$null
Write-Host 'This script never deletes or edits files.'
