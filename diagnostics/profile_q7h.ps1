# Quran7Hours: repeatable on-device frame probe. Windows PowerShell 5.1 compatible.
# Usage: .\diagnostics\profile_q7h.ps1 -Swipes 12 -DurationMs 220
# Run on a RELEASE or PROFILEABLE build and real device for representative results.
param(
  [int]$Swipes = 12,
  [int]$DurationMs = 220,
  [int]$X = 500,
  [int]$YStart = 1400,
  [int]$YEnd = 420,
  [string]$Package = "raf.console.quran7hours"
)
$ErrorActionPreference = "Stop"
$adb = Get-Command adb -ErrorAction Stop
$devices = @(& adb devices | Select-String "\sdevice$")
if ($devices.Count -ne 1) { throw "Connect exactly one authorized Android device: adb devices" }
$folder = Join-Path (Get-Location).Path "q7h_profile_results"
New-Item -ItemType Directory -Force -Path $folder | Out-Null
$stamp = Get-Date -Format "yyyyMMdd_HHmmss"
Write-Host "Starting $Package. The test swipes vertically; open Tafsir or Hafiz before measuring their scroll."
& adb shell am start -n "$Package/.ui.MainActivity" | Out-Null
Start-Sleep -Seconds 3
& adb shell dumpsys gfxinfo $Package reset | Out-Null
1..$Swipes | ForEach-Object { & adb shell input swipe $X $YStart $X $YEnd $DurationMs | Out-Null }
Start-Sleep -Seconds 2
$raw = Join-Path $folder "gfxinfo_$stamp.txt"
& adb shell dumpsys gfxinfo $Package framestats | Out-File -FilePath $raw -Encoding UTF8
$lines = Get-Content $raw
$headerLine = $lines | Where-Object { $_ -match '^Flags,IntendedVsync,' } | Select-Object -First 1
if (-not $headerLine) { Write-Warning "No framestats CSV section found; inspect $raw"; exit 0 }
$columns = @($headerLine.Split(','))
$start = [array]::IndexOf($columns, 'IntendedVsync')
$end = [array]::IndexOf($columns, 'FrameCompleted')
$flags = [array]::IndexOf($columns, 'Flags')
if ($start -lt 0 -or $end -lt 0) { throw "Unexpected framestats columns; raw result saved: $raw" }
$times = New-Object 'System.Collections.Generic.List[double]'
foreach ($line in $lines) {
  if ($line -notmatch '^\d+,\d+,') { continue }
  $fields = @($line.Trim().Split(','))
  if ($fields.Count -le $end) { continue }
  if ($fields[$flags] -ne '0') { continue }
  $a = [double]::Parse($fields[$start],[Globalization.CultureInfo]::InvariantCulture)
  $b = [double]::Parse($fields[$end],[Globalization.CultureInfo]::InvariantCulture)
  if ($b -le $a) { continue }
  [void]$times.Add(($b-$a)/1000000.0)
}
if ($times.Count -eq 0) { Write-Warning "No valid frames detected; inspect $raw"; exit 0 }
$sorted = @($times | Sort-Object)
$n=$sorted.Count
$p50=$sorted[[int][Math]::Floor(($n-1)*0.50)]
$p95=$sorted[[int][Math]::Floor(($n-1)*0.95)]
$p99=$sorted[[int][Math]::Floor(($n-1)*0.99)]
$over16=@($sorted | Where-Object { $_ -gt 16.67 }).Count
$over33=@($sorted | Where-Object { $_ -gt 33.33 }).Count
$frozen=@($sorted | Where-Object { $_ -ge 700 }).Count
$summary = @"
Quran7Hours frame timings ($stamp)
Device: $(& adb shell getprop ro.product.model)
Package: $Package
Valid frames: $n
P50: $([Math]::Round($p50,2)) ms
P95: $([Math]::Round($p95,2)) ms
P99: $([Math]::Round($p99,2)) ms
>16.67ms: $over16
>33.33ms: $over33
>=700ms: $frozen
Note: 16.67ms assumes 60Hz; adapt to actual panel refresh rate.
GfxInfo: $raw
"@
$summary | Tee-Object -FilePath (Join-Path $folder "summary_$stamp.txt")
Write-Host "Take a SECOND trace in the same workflow before and after patch15 for a meaningful comparison."
