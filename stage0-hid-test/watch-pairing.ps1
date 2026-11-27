param(
    [string]$adb = "E:\Code\BuildingSoftWare\android-sdk\platform-tools\adb.exe",
    [int]$seconds = 150
)

$root = $PSScriptRoot
$deadline = (Get-Date).AddSeconds($seconds)
$tapped = 0

while ((Get-Date) -lt $deadline) {
    $focus = & $adb shell "dumpsys window | grep mCurrentFocus" 2>$null
    if ($focus -match "Pairing|pairing") {
        & $adb shell "uiautomator dump /sdcard/p.xml" 2>$null | Out-Null
        & $adb pull /sdcard/p.xml "$root\p.xml" 2>$null | Out-Null
        try {
            $xml = [xml](Get-Content "$root\p.xml" -Encoding UTF8)
            foreach ($n in $xml.SelectNodes("//node")) {
                $t = $n.text
                if ($t -eq '配对' -or $t -eq 'PAIR' -or $t -eq '确定' -or $t -eq '是') {
                    if ($n.bounds -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
                        $x1 = [int]$matches[1]; $y1 = [int]$matches[2]
                        $x2 = [int]$matches[3]; $y2 = [int]$matches[4]
                        $cx = [int](($x1 + $x2) / 2)
                        $cy = [int](($y1 + $y2) / 2)
                        & $adb shell input tap $cx $cy
                        Write-Host "tapped '$t' at $cx,$cy  ($(Get-Date -Format HH:mm:ss))"
                        $tapped++
                        Start-Sleep -Milliseconds 800
                    }
                }
            }
        } catch {
            Write-Host "ui parse failed"
        }
    }
    Start-Sleep -Milliseconds 300
}

Write-Host "watcher finished, taps=$tapped"
