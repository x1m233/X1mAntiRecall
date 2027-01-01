param([string]$Jdk = 'D:\jdk-21.0.2')
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$out = Join-Path $root 'build\tests'
Remove-Item -Recurse -Force $out -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $out | Out-Null
$src = @(
    (Join-Path $root 'src\main\java\com\x1m\wxantirecall\RecallRecord.java'),
    (Join-Path $root 'src\main\java\com\x1m\wxantirecall\FunStats.java'),
    (Join-Path $root 'src\main\java\com\x1m\wxantirecall\ExcuseGenerator.java'),
    (Join-Path $root 'src\main\java\com\x1m\wxantirecall\LocatorCodec.java'),
    (Join-Path $root 'tests\FunStatsTest.java'),
    (Join-Path $root 'tests\ExcuseGeneratorTest.java'),
    (Join-Path $root 'tests\LocatorCodecTest.java')
)
& "$Jdk\bin\javac.exe" -encoding UTF-8 -d $out @src
if ($LASTEXITCODE) { throw 'test compile failed' }
& "$Jdk\bin\java.exe" -cp $out FunStatsTest
if ($LASTEXITCODE) { throw 'FunStatsTest failed' }
& "$Jdk\bin\java.exe" -cp $out ExcuseGeneratorTest
if ($LASTEXITCODE) { throw 'ExcuseGeneratorTest failed' }
& "$Jdk\bin\java.exe" -cp $out LocatorCodecTest
if ($LASTEXITCODE) { throw 'LocatorCodecTest failed' }
