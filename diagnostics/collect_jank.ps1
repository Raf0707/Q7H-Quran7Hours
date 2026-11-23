param([string]$Package = 'raf.console.quran7hours', [string]$Scenario = 'tafsir_scroll')
$ErrorActionPreference = 'Stop'
$adb = Get-Command adb -ErrorAction Stop
$stamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$out = Join-Path (Get-Location) ("q7h_jank_{0}_{1}.txt" -f $Scenario,$stamp)
Write-Host 'Подключите телефон по ADB и откройте выбранный экран приложения.'
& adb devices -l
Read-Host 'Нажмите Enter для начала сценария'
& adb shell dumpsys gfxinfo $Package reset | Out-Null
Write-Host 'Теперь прокрутите список или нарисуйте 15–20 отметок без остановок.'
Read-Host 'После выполнения нажмите Enter для сохранения результатов'
& adb shell dumpsys gfxinfo $Package framestats | Out-File -FilePath $out -Encoding utf8
Write-Host "Метрики сохранены: $out"
