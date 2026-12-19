param(
    [string]$Sdk = 'D:\androidsdk',
    [string]$Jdk = 'D:\jdk-21.0.2',
    [string]$Keystore = '',
    [string]$KsPass = 'android',
    [string]$KeyPass = 'android',
    [string]$OutApk = ''
)

# Native tools (javac/d8/apksigner) write progress notes to stderr; check
# $LASTEXITCODE explicitly after each step instead of treating stderr as fatal.
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$proj = $root
Add-Type -AssemblyName System.IO.Compression.FileSystem

$b = Join-Path $root 'build'
Remove-Item -Recurse -Force $b -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$b\classes","$b\dex","$root\libs" | Out-Null

# --- toolchain discovery -----------------------------------------------------
if (-not (Test-Path "$Jdk\bin\javac.exe")) { throw "JDK not found at $Jdk. Pass -Jdk <path>." }
if (-not (Test-Path "$Sdk\build-tools")) { throw "Android SDK not found at $Sdk. Pass -Sdk <path>." }
$btDir = Get-ChildItem "$Sdk\build-tools" -Directory | Sort-Object { [version]($_.Name -replace '[^0-9.].*$','') } -Descending | Select-Object -First 1
$BT = $btDir.FullName
$platformDir = Get-ChildItem "$Sdk\platforms" -Directory | Where-Object { $_.Name -match '^android-\d+$' } | Sort-Object { [int]($_.Name -replace 'android-','') } -Descending | Select-Object -First 1
$AJAR = Join-Path $platformDir.FullName 'android.jar'
if (-not (Test-Path $AJAR)) { throw "android.jar not found under $Sdk\platforms." }
$env:JAVA_HOME = $Jdk
$env:PATH = "$Jdk\bin;$BT;$env:PATH"

# --- libxposed API 102 (compileOnly) -----------------------------------------
$libJar = Join-Path $root 'libs\libxposed-api-102.jar'
if (-not (Test-Path $libJar)) {
    Write-Host '[1/6] Downloading io.github.libxposed:api:102.0.0 ...'
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    $aar = Join-Path $b 'api-102.0.0.aar'
    $url = 'https://repo1.maven.org/maven2/io/github/libxposed/api/102.0.0/api-102.0.0.aar'
    Invoke-WebRequest -Uri $url -OutFile $aar -UseBasicParsing
    $az = [System.IO.Compression.ZipFile]::OpenRead($aar)
    try {
        $entry = $az.GetEntry('classes.jar')
        $in = $entry.Open()
        $out = [System.IO.File]::Open($libJar, [System.IO.FileMode]::Create)
        try { $in.CopyTo($out) } finally { $out.Dispose(); $in.Dispose() }
    } finally { $az.Dispose() }
}

# --- resources + manifest ----------------------------------------------------
Write-Host '[2/6] aapt2 compile/link ...'
& "$BT\aapt2.exe" compile --dir "$proj\res" -o "$b\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile failed' }
& "$BT\aapt2.exe" link -o "$b\base.apk" -I $AJAR --manifest "$proj\AndroidManifest.xml" -R "$b\res.zip" --min-sdk-version 27 --target-sdk-version 35 --auto-add-overlay
if ($LASTEXITCODE) { throw 'aapt2 link failed' }

# --- java -> dex -------------------------------------------------------------
Write-Host '[3/6] javac ...'
$src = Get-ChildItem -Recurse "$proj\src\main\java" -Filter *.java | ForEach-Object { $_.FullName }
& "$Jdk\bin\javac.exe" -source 11 -target 11 -nowarn -encoding UTF-8 -classpath "$AJAR;$libJar" -d "$b\classes" @src
if ($LASTEXITCODE) { throw 'javac failed' }

Write-Host '[4/6] d8 ...'
$cls = Get-ChildItem -Recurse "$b\classes" -Filter *.class | ForEach-Object { $_.FullName }
& "$Jdk\bin\java.exe" -Xmx1g -cp "$BT\lib\d8.jar" com.android.tools.r8.D8 --lib $AJAR --min-api 27 --release --output "$b\dex" @cls
if ($LASTEXITCODE) { throw 'd8 failed' }

$zip = [System.IO.Compression.ZipFile]::Open("$b\base.apk", 'Update')
try {
    $old = $zip.GetEntry('classes.dex'); if ($old) { $old.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$b\dex\classes.dex", 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    foreach ($rel in @('java_init.list','module.prop','scope.list')) {
        $entryName = "META-INF/xposed/$rel"
        $old = $zip.GetEntry($entryName); if ($old) { $old.Delete() }
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$proj\src\main\resources\META-INF\xposed\$rel", $entryName, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally { $zip.Dispose() }

# --- sign --------------------------------------------------------------------
if (-not $Keystore) { $Keystore = Join-Path $root 'debug.keystore' }
if (-not (Test-Path $Keystore)) {
    Write-Host '[5/6] Generating debug keystore ...'
    & "$Jdk\bin\keytool.exe" -genkeypair -keystore $Keystore -storepass $KsPass -keypass $KeyPass -alias x1m -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=X1mAntiRecall, O=X1m, C=CN'
    if ($LASTEXITCODE) { throw 'keytool failed' }
}
Write-Host '[6/6] zipalign + apksigner ...'
& "$BT\zipalign.exe" -f 4 "$b\base.apk" "$b\aligned.apk"
if ($LASTEXITCODE) { throw 'zipalign failed' }
if (-not $OutApk) { $OutApk = Join-Path $root 'X1mAntiRecall-release.apk' }
& "$BT\apksigner.bat" sign --ks $Keystore --ks-pass "pass:$KsPass" --key-pass "pass:$KeyPass" --min-sdk-version 27 --v1-signing-enabled true --v2-signing-enabled true --out $OutApk "$b\aligned.apk"
if ($LASTEXITCODE) { throw 'apksigner failed' }
& "$BT\apksigner.bat" verify --print-certs $OutApk | Select-Object -First 2
Get-Item $OutApk | Select-Object FullName, Length | Format-List
