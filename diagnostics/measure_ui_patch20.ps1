param([string]$Package="raf.console.quran7hours",[string]$Out="Q7H_JANK_PATCH20")
$ErrorActionPreference="Stop"
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { throw "ADB не найден: запустите скрипт из Android Studio Terminal с ADB в PATH" }
New-Item -ItemType Directory -Force -Path $Out | Out-Null
& adb shell dumpsys gfxinfo $Package reset | Out-Null
Write-Host "Откройте Тафсир, прокрутите 15 секунд, откройте меню, переключите Play/Pause. Затем нажмите Enter."
Read-Host | Out-Null
& adb shell dumpsys gfxinfo $Package framestats | Out-File -FilePath (Join-Path $Out 'frames.txt') -Encoding utf8
& adb shell dumpsys meminfo $Package | Out-File -FilePath (Join-Path $Out 'memory.txt') -Encoding utf8
& adb shell ps -A -T | Select-String -Pattern $Package | Out-File -FilePath (Join-Path $Out 'threads.txt') -Encoding utf8
Write-Host "Снимки сохранены в ${Out}: frames.txt, memory.txt, threads.txt"
