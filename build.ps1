# AgentScreensaver 构建脚本
# 用法: pwsh -File build.ps1
$ErrorActionPreference = "Continue"

$Src   = "D:\workspaces\Retired-TV\tools\screensaver\AgentScreensaver-src"
$Build = "D:\workspaces\Retired-TV\tools\screensaver\build-out"
$BT    = "D:\Android\Sdk\build-tools\34.0.0"
$Jdk   = "D:\Android\jdk-17\PFiles64\Eclipse Adoptium\jdk-17.0.20.101-hotspot"
$Jar   = "D:\Android\Sdk\platforms\android-35\android.jar"
$Ks    = "D:\workspaces\Retired-TV\tools\GlassLauncher43-build\debug.keystore"

$Aapt     = "$BT\aapt.exe"
$ZipAlign = "$BT\zipalign.exe"
$Apksigner = "$BT\apksigner.bat"
$D8       = "$BT\d8.bat"
$Javac    = "$Jdk\bin\javac.exe"

foreach($x in @($Aapt,$ZipAlign,$Apksigner,$D8,$Javac,$Jar,$Ks)){
  if(-not (Test-Path $x)){ throw "缺少构建依赖: $x" }
}

if(Test-Path $Build){ Remove-Item $Build -Recurse -Force }
foreach($d in @("gen","classes","dex")){ New-Item -ItemType Directory -Path "$Build\$d" -Force | Out-Null }

Write-Output "=== 1/6 aapt package（资源+Manifest）==="
& $Aapt package -f -J "$Build\gen" -M "$Src\AndroidManifest.xml" -S "$Src\res" -A "$Src\assets" -I $Jar -F "$Build\base.apk" 2>&1 | ForEach-Object { $_.ToString() }
if(-not (Test-Path "$Build\base.apk")){ throw "aapt package 失败" }
if(-not (Test-Path "$Build\gen\R.java")){ throw "未生成 R.java" }

Write-Output "=== 2/6 javac 编译 Java ==="
$files = Get-ChildItem "$Src\java" -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
$files += Get-ChildItem "$Build\gen" -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
& $Javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $Jar -classpath "$Build\gen" -d "$Build\classes" $files 2>&1 | ForEach-Object { $_.ToString() }
if($LASTEXITCODE -ne 0){ throw "javac 失败 exit=$LASTEXITCODE" }

Write-Output "=== 3/6 d8 转 dex ==="
Push-Location $Build
# 类文件路径写入响应文件，用 @file 传给 d8（77+ 个绝对路径会超出 Windows 命令行长度限制）
(Get-ChildItem "$Build\classes" -Recurse -Filter "*.class" | ForEach-Object { $_.FullName }) | Set-Content "$Build\classpath.txt"
# min-api 17 = Android 4.2（与 AndroidManifest 的 minSdkVersion 一致）
& $D8 --release --min-api 17 --lib $Jar --output "$Build\dex" "@$Build\classpath.txt" 2>&1 | ForEach-Object { $_.ToString() }
Pop-Location
if($LASTEXITCODE -ne 0){ throw "d8 失败 exit=$LASTEXITCODE" }
$dex = Get-ChildItem "$Build\dex" -Filter "classes*.dex" | Select-Object -First 1
if(-not $dex){ throw "未生成 dex" }

Write-Output "=== 4/6 打包 dex 进 apk（相对路径，条目名=classes.dex）==="
Push-Location "$Build\dex"
& $Aapt add "$Build\base.apk" "classes.dex" 2>&1 | ForEach-Object { $_.ToString() }
Pop-Location
if($LASTEXITCODE -ne 0){ throw "aapt add 失败" }
Copy-Item "$Build\base.apk" "$Build\packed.apk" -Force

Write-Output "=== 5/6 zipalign ==="
& $ZipAlign -f 4 "$Build\packed.apk" "$Build\aligned.apk" 2>&1 | ForEach-Object { $_.ToString() }
if($LASTEXITCODE -ne 0){ throw "zipalign 失败" }

Write-Output "=== 6/6 apksigner 签名 ==="
# v1 给 Android 4.2–6.0，v2/v3 给 Android 7.0+（新盒子更严格），一次签名同时兼容
& $Apksigner sign --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --ks $Ks --ks-pass pass:android --key-pass pass:android --out "$Build\AgentScreensaver.apk" "$Build\aligned.apk" 2>&1 | ForEach-Object { $_.ToString() }
if($LASTEXITCODE -ne 0){ throw "apksigner 失败" }

Write-Output "=== 校验条目名（必须为 classes.dex）==="
$Aapt = $Aapt
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z=[System.IO.Compression.ZipFile]::OpenRead("$Build\AgentScreensaver.apk")
if(-not ($z.Entries | Where-Object { $_.FullName -eq "classes.dex" })){ throw "APK 缺少根 classes.dex" }
$z.Dispose()
Write-Output "classes.dex 条目正常"

Write-Output "=== 验证 ==="
& $Apksigner verify --print-certs "$Build\AgentScreensaver.apk" 2>&1 | ForEach-Object { $_.ToString() }
& $Aapt dump badging "$Build\AgentScreensaver.apk" 2>&1 | Select-String -Pattern "^package|sdkVersion|targetSdk|launchable|application-label" | ForEach-Object { $_.Line }
Get-Item "$Build\AgentScreensaver.apk" | Select-Object Length,FullName
Write-Output "BUILD OK"
