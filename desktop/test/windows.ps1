# Uses the packaged Windows app as a person would: the live wallpaper, the keys that open the add bar, and
# closing and reopening. Leaves pictures in desktop\build. Usage: windows.ps1 <Uphill.exe>
param([string]$app)
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Windows.Forms, System.Drawing
Add-Type -Namespace Win -Name Keys -MemberDefinition '[DllImport("user32.dll")] public static extern void keybd_event(byte key, byte scan, uint flags, UIntPtr extra);'
$out = "$pwd\desktop\build"
$env:UPHILL_DATA = "$env:RUNNER_TEMP\uphill-windows"
New-Item -ItemType Directory -Force $env:UPHILL_DATA | Out-Null
$json = "$env:UPHILL_DATA\uphill.json"
$today = Get-Date -Format "yyyy-MM-dd"; $tomorrow = (Get-Date).AddDays(1).ToString("yyyy-MM-dd")
@"
{"tasks":[{"id":1790000000000001,"title":"Morning walk","weight":2,"date":"$today","done":true},
{"id":1790000000000002,"title":"Finish the slides","weight":3,"date":"$today","done":false,"steps":[{"text":"Outline","done":true},{"text":"Charts","done":false}]}],
"settings":{"desktopWallpaper":true,"quickKeys":1,"scene":"DESERT"}}
"@ | ForEach-Object { [IO.File]::WriteAllText($json, $_) }

function Clear-Desktop { (New-Object -ComObject Shell.Application).MinimizeAll(); Start-Sleep 2 }
function Get-Picture($name) {
  $b = [Windows.Forms.Screen]::PrimaryScreen.Bounds
  $i = New-Object Drawing.Bitmap $b.Width, $b.Height
  [Drawing.Graphics]::FromImage($i).CopyFromScreen(0, 0, 0, 0, $i.Size)
  $i.Save("$out\$name.png"); $i
}
# How much of the screen looks different, 0 to 1.
function Compare-Picture($a, $b) {
  $n = 0; $all = 0
  for ($x = 5; $x -lt $a.Width; $x += 25) { for ($y = 5; $y -lt $a.Height; $y += 25) {
    $p = $a.GetPixel($x, $y); $q = $b.GetPixel($x, $y); $all++
    if ([Math]::Abs($p.R - $q.R) + [Math]::Abs($p.G - $q.G) + [Math]::Abs($p.B - $q.B) -gt 24) { $n++ }
  } }
  $n / $all
}
$problems = @()
function Check($what, $good, $detail) { Write-Host "$(if ($good) { 'ok  ' } else { 'FAIL' }) $what $detail"; if (-not $good) { $script:problems += $what } }
function Read-Tasks { (Get-Content $json -Raw | ConvertFrom-Json).tasks }

Clear-Desktop
$before = Get-Picture "win-1-before"
Start-Process $app -ArgumentList "--background"
Start-Sleep 12
$wallpaper = Get-Picture "win-2-wallpaper"
$d = Compare-Picture $before $wallpaper
Check "the scene is on the desktop, without a window" ($d -gt 0.7) "$([Math]::Round($d, 2)) changed"

$up = 2; foreach ($k in 0x11, 0x10, 0x55) { [Win.Keys]::keybd_event($k, 0, 0, [UIntPtr]::Zero) }
Start-Sleep -Milliseconds 80
foreach ($k in 0x55, 0x10, 0x11) { [Win.Keys]::keybd_event($k, 0, $up, [UIntPtr]::Zero) }
Start-Sleep 3
[Windows.Forms.SendKeys]::SendWait("Gym tomorrow 6pm"); Start-Sleep 1
Get-Picture "win-3-add" | Out-Null
[Windows.Forms.SendKeys]::SendWait("{ENTER}"); Start-Sleep 2
$gym = Read-Tasks | Where-Object { $_.title -eq "Gym" }
Check "typed into the add bar" ($gym -and $gym.date -eq $tomorrow -and $gym.time -eq 1080) "$($gym.title) $($gym.date) $($gym.time)"
$after = Get-Picture "win-4-added"
$d = Compare-Picture $wallpaper $after
Check "the add bar closes" ($d -lt 0.05) "$([Math]::Round($d, 2)) changed"

$second = Start-Process $app -PassThru; Start-Sleep 5
$d = Compare-Picture $wallpaper (Get-Picture "win-5-window")
Check "opening it again shows the window" ($d -gt 0.2) "$([Math]::Round($d, 2)) changed"
Check "and only one keeps running" ($second.HasExited) ""

Stop-Process -Name explorer -Force; Start-Sleep 3
if (-not (Get-Process explorer -ErrorAction SilentlyContinue)) { Start-Process explorer }
Start-Sleep 15
Clear-Desktop
$d = Compare-Picture $wallpaper (Get-Picture "win-6-explorer")
Check "the scene survives a restart of Explorer" ($d -lt 0.15) "$([Math]::Round($d, 2)) changed"

Stop-Process -Name Uphill -Force; Start-Sleep 3
Clear-Desktop
$d = Compare-Picture $before (Get-Picture "win-7-after")
Check "the old wallpaper is back afterwards" ($d -lt 0.15) "$([Math]::Round($d, 2)) changed"
if ($problems) { throw "Failed: $($problems -join '; ')" }
