# 多版本打包：針對 26.1~26.4.1 各產出一個 jar 到 build/libs/all/
$ErrorActionPreference = "Stop"

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root

$entries = @(
  @{ v = "26.1";   fab = "0.145.1+26.1" },
  @{ v = "26.1.1"; fab = "0.145.4+26.1.1" },
  @{ v = "26.1.2"; fab = "0.155.5+26.1.2" },
  @{ v = "26.2";   fab = "0.161.2+26.2" },
  @{ v = "26.3";   fab = "0.170.0+26.3" },
  @{ v = "26.4";   fab = "0.169.4+26.4" },
  @{ v = "26.4.1"; fab = "0.170.0+26.4.1" }
)

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
$propsPath = Join-Path $root "gradle.properties"
$original = [System.IO.File]::ReadAllText($propsPath)
$staging = Join-Path $root "build-all-staging"
if (Test-Path $staging) {
  Remove-Item $staging -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $staging | Out-Null

$failed = @()
try {
  foreach ($e in $entries) {
    $v = $e.v
    $fab = $e.fab
    Write-Host ""
    Write-Host "===== Building for Minecraft $v (fabric $fab) =====" -ForegroundColor Cyan

    $props = @"
minecraft_version=$v
loader_version=0.20.1
loom_version=1.19.7
fabric_version=$fab

mod_version=1.0.0
maven_group=com.videomap
archives_base_name=videomap

org.gradle.jvmargs=-Xmx3G
"@
    [System.IO.File]::WriteAllText($propsPath, $props, $utf8NoBom)

    $log = "build-log-$v.txt"
    # gradlew 的 javac note 會輸出到 stderr，PS 5.1 在 Stop 模式下會誤判為錯誤
    $ErrorActionPreference = "Continue"
    & .\gradlew.bat clean build --no-daemon *> $log
    $code = $LASTEXITCODE
    $ErrorActionPreference = "Stop"
    if ($code -ne 0) {
      Write-Host "[FAIL] $v - see $log" -ForegroundColor Red
      $failed += $v
      continue
    }

    $jar = Join-Path $root "build/libs/videomap-1.0.0.jar"
    $dest = Join-Path $staging "videomap-1.0.0-mc$v.jar"
    Copy-Item $jar $dest -Force
    Write-Host "[OK] $v -> $dest" -ForegroundColor Green
  }
} finally {
  # 還原 gradle.properties（即使中途失敗）
  [System.IO.File]::WriteAllText($propsPath, $original, $utf8NoBom)
}

# 最後一次過複製到 build/libs/all（避免 clean 刪除）
$out = Join-Path $root "build/libs/all"
New-Item -ItemType Directory -Force -Path $out | Out-Null
Get-ChildItem $staging -Filter "*.jar" | ForEach-Object {
  Copy-Item $_.FullName (Join-Path $out $_.Name) -Force
}

Write-Host ""
Write-Host "===== Done. Jars in $out =====" -ForegroundColor Cyan
Get-ChildItem $out | Select-Object Name, Length
if ($failed.Count -gt 0) {
  Write-Host "Failed versions: $($failed -join ', ')" -ForegroundColor Red
  exit 1
}
