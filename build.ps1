param(
    [string]$Sdk = 'D:\androidsdk',
    [string]$Jdk = 'D:\jdk-21.0.2',
    [string]$Keystore = '',
    [string]$KsPass = 'android',
    [string]$KeyPass = 'android',
    [string]$OutApk = ''
)

# Native tools (javac/d8/apksigner) may write notes to stderr; check $LASTEXITCODE explicitly.
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Add-Type -AssemblyName System.IO.Compression.FileSystem
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$b = Join-Path $root 'build'
Remove-Item -Recurse -Force $b -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$b\classes","$b\dex","$root\libs" | Out-Null

if (-not (Test-Path "$Jdk\bin\javac.exe")) { throw "JDK not found at $Jdk. Pass -Jdk <path>." }
if (-not (Test-Path "$Sdk\build-tools")) { throw "Android SDK not found at $Sdk. Pass -Sdk <path>." }
$btDir = Get-ChildItem "$Sdk\build-tools" -Directory | Sort-Object { [version]($_.Name -replace '[^0-9.].*$','') } -Descending | Select-Object -First 1
$BT = $btDir.FullName
$platformDir = Get-ChildItem "$Sdk\platforms" -Directory | Where-Object { $_.Name -match '^android-\d+$' } | Sort-Object { [int]($_.Name -replace 'android-','') } -Descending | Select-Object -First 1
$AJAR = Join-Path $platformDir.FullName 'android.jar'
if (-not (Test-Path $AJAR)) { throw "android.jar not found under $Sdk\platforms." }
$env:JAVA_HOME = $Jdk
$env:PATH = "$Jdk\bin;$BT;$env:PATH"

function Get-File([string]$Url, [string]$Dest) {
    if (Test-Path $Dest) { return }
    Write-Host "  downloading $(Split-Path $Dest -Leaf) ..."
    Invoke-WebRequest -Uri $Url -OutFile $Dest -UseBasicParsing
}

function Get-AarJar([string]$Url, [string]$Dest) {
    if (Test-Path $Dest) { return }
    $tmp = Join-Path $b ([IO.Path]::GetFileName($Dest) + '.aar.tmp')
    Get-File $Url $tmp
    $az = [System.IO.Compression.ZipFile]::OpenRead($tmp)
    try {
        $entry = $az.GetEntry('classes.jar')
        $in = $entry.Open()
        $out = [System.IO.File]::Open($Dest, [System.IO.FileMode]::Create)
        try { $in.CopyTo($out) } finally { $out.Dispose(); $in.Dispose() }
    } finally { $az.Dispose() }
}

Write-Host '[1/6] Resolving libxposed compile/runtime libraries ...'
$apiJar = Join-Path $root 'libs\libxposed-api-102.jar'
$serviceJar = Join-Path $root 'libs\libxposed-service-102.jar'
$interfaceJar = Join-Path $root 'libs\libxposed-interface-102.jar'
$annotationJar = Join-Path $root 'libs\libxposed-annotation-1.0.jar'
$androidxJar = Join-Path $root 'libs\androidx-annotation-1.8.0.jar'
Get-AarJar 'https://repo1.maven.org/maven2/io/github/libxposed/api/102.0.0/api-102.0.0.aar' $apiJar
Get-AarJar 'https://repo1.maven.org/maven2/io/github/libxposed/service/102.0.0/service-102.0.0.aar' $serviceJar
Get-AarJar 'https://repo1.maven.org/maven2/io/github/libxposed/interface/102.0.0/interface-102.0.0.aar' $interfaceJar
Get-File 'https://repo1.maven.org/maven2/io/github/libxposed/annotation/1.0.0/annotation-1.0.0.jar' $annotationJar
Get-File 'https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.8.0/annotation-1.8.0.jar' $androidxJar
$compileCp = "$AJAR;$apiJar;$serviceJar;$interfaceJar;$annotationJar;$androidxJar"

Write-Host '[2/6] aapt2 compile/link ...'
& "$BT\aapt2.exe" compile --dir "$root\res" -o "$b\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile failed' }
& "$BT\aapt2.exe" link -o "$b\base.apk" -I $AJAR --manifest "$root\AndroidManifest.xml" -R "$b\res.zip" --min-sdk-version 27 --target-sdk-version 35 --auto-add-overlay
if ($LASTEXITCODE) { throw 'aapt2 link failed' }

Write-Host '[3/6] javac ...'
$src = Get-ChildItem -Recurse "$root\src\main\java" -Filter *.java | ForEach-Object { $_.FullName }
& "$Jdk\bin\javac.exe" -source 11 -target 11 -nowarn -encoding UTF-8 -classpath $compileCp -d "$b\classes" @src
if ($LASTEXITCODE) { throw 'javac failed' }

Write-Host '[4/6] d8 ...'
$cls = Get-ChildItem -Recurse "$b\classes" -Filter *.class | ForEach-Object { $_.FullName }
$d8Inputs = @($cls) + @($serviceJar, $interfaceJar, $annotationJar, $androidxJar)
& "$Jdk\bin\java.exe" -Xmx1g -cp "$BT\lib\d8.jar" com.android.tools.r8.D8 --lib $AJAR --min-api 27 --release --output "$b\dex" @d8Inputs
if ($LASTEXITCODE) { throw 'd8 failed' }

$zip = [System.IO.Compression.ZipFile]::Open("$b\base.apk", 'Update')
try {
    $old = $zip.GetEntry('classes.dex'); if ($old) { $old.Delete() }
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$b\dex\classes.dex", 'classes.dex', [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    foreach ($rel in @('java_init.list','module.prop','scope.list')) {
        $entryName = "META-INF/xposed/$rel"
        $old = $zip.GetEntry($entryName); if ($old) { $old.Delete() }
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$root\src\main\resources\META-INF\xposed\$rel", $entryName, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
    }
} finally { $zip.Dispose() }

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
