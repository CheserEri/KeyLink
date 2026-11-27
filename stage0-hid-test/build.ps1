$ErrorActionPreference = "Stop"

$sdk = "E:\Code\BuildingSoftWare\android-sdk"
$bt  = "$sdk\build-tools\34.0.0"
$jar = "$sdk\platforms\android-34\android.jar"
$root = $PSScriptRoot
$out = "$root\build"

Write-Host "== clean =="
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory $out | Out-Null
New-Item -ItemType Directory "$out\classes" | Out-Null
New-Item -ItemType Directory "$out\dex" | Out-Null

Write-Host "== aapt2 compile =="
& "$bt\aapt2.exe" compile --dir "$root\res" -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "== aapt2 link =="
& "$bt\aapt2.exe" link -o "$out\base.apk" -I $jar --manifest "$root\AndroidManifest.xml" --min-sdk-version 28 --target-sdk-version 30 "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "== javac =="
$src = (Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& javac -source 1.8 -target 1.8 -encoding UTF-8 -bootclasspath $jar -classpath $jar -d "$out\classes" $src
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "== d8 =="
$cls = (Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName })
& "$bt\d8.bat" --lib $jar --min-api 28 --output "$out\dex" $cls
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "== package classes.dex =="
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\base.apk", 'Update')
$entry = $zip.GetEntry("classes.dex")
if ($entry -ne $null) { $entry.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()

Write-Host "== zipalign =="
& "$bt\zipalign.exe" -f -p 4 "$out\base.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "== sign =="
$ks = "$root\debug.keystore"
if (-not (Test-Path $ks)) {
    & keytool -genkeypair -keystore $ks -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --out "$root\hidtest.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "== done: $root\hidtest.apk =="
