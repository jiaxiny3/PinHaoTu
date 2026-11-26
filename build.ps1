param([string]$JavaHome = $env:JAVA_HOME, [string]$VersionName = '0.2.0', [int]$VersionCode = 3)
$ErrorActionPreference = 'Stop'
$projectDir = $PSScriptRoot
$toolsRoot = Join-Path (Split-Path $projectDir -Parent) '.tooling'
if (-not $JavaHome) { $JavaHome = 'C:\Program Files\Java\jdk-17.0.1' }
$env:JAVA_HOME = $JavaHome
$buildTools = Join-Path $toolsRoot 'build-tools\android-15'
$androidJar = Join-Path $toolsRoot 'platform\android-35\android.jar'
if ($env:ANDROID_HOME) {
    $androidJar = Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'
    $buildTools = Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
}
if (-not (Test-Path -LiteralPath $androidJar)) { throw 'Android SDK is missing. See README.md.' }
$buildDir = Join-Path $projectDir 'build\manual'
$distDir = Join-Path $projectDir 'dist'
foreach ($dir in @($buildDir,$distDir,(Join-Path $buildDir 'generated'),(Join-Path $buildDir 'classes'),(Join-Path $buildDir 'dex'),(Join-Path $projectDir '.keys'))) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}
function Run-Tool([string]$program, [string[]]$toolArgs) {
    & $program @toolArgs
    if ($LASTEXITCODE -ne 0) { throw "Tool failed ($LASTEXITCODE): $program" }
}
$manifest = [IO.File]::ReadAllText((Join-Path $projectDir 'app\src\main\AndroidManifest.xml'))
$manifest = $manifest.Replace('<manifest ', '<manifest package="com.pinhao.app" ')
[IO.File]::WriteAllText((Join-Path $buildDir 'AndroidManifest.xml'),$manifest,[Text.UTF8Encoding]::new($false))
Run-Tool (Join-Path $buildTools 'aapt2.exe') @('compile','--dir',(Join-Path $projectDir 'app\src\main\res'),'-o',(Join-Path $buildDir 'resources.zip'))
Run-Tool (Join-Path $buildTools 'aapt2.exe') @('link','-o',(Join-Path $buildDir 'base.apk'),'--manifest',(Join-Path $buildDir 'AndroidManifest.xml'),'-I',$androidJar,'-A',(Join-Path $projectDir 'app\src\main\assets'),'--java',(Join-Path $buildDir 'generated'),'--min-sdk-version','29','--target-sdk-version','35','--version-code',"$VersionCode",'--version-name',$VersionName,(Join-Path $buildDir 'resources.zip'))
$sourceFiles = @(Get-ChildItem (Join-Path $projectDir 'app\src\main\java'),(Join-Path $buildDir 'generated') -Recurse -Filter '*.java' | ForEach-Object FullName)
Run-Tool (Join-Path $JavaHome 'bin\javac.exe') (@('-encoding','UTF-8','--release','8','-classpath',$androidJar,'-d',(Join-Path $buildDir 'classes')) + $sourceFiles)
Run-Tool (Join-Path $JavaHome 'bin\jar.exe') @('cf',(Join-Path $buildDir 'classes.jar'),'-C',(Join-Path $buildDir 'classes'),'.')
Run-Tool (Join-Path $JavaHome 'bin\java.exe') @('-cp',(Join-Path $buildTools 'lib\d8.jar'),'com.android.tools.r8.D8','--lib',$androidJar,'--min-api','29','--output',(Join-Path $buildDir 'dex'),(Join-Path $buildDir 'classes.jar'))
Run-Tool (Join-Path $JavaHome 'bin\jar.exe') @('uf',(Join-Path $buildDir 'base.apk'),'-C',(Join-Path $buildDir 'dex'),'classes.dex')
Run-Tool (Join-Path $buildTools 'zipalign.exe') @('-f','4',(Join-Path $buildDir 'base.apk'),(Join-Path $buildDir 'aligned.apk'))
$keyFile = Join-Path $projectDir '.keys\development.jks'
if (-not $env:PINHAO_SIGNING_PASSWORD) { throw 'Set PINHAO_SIGNING_PASSWORD to the local development keystore password.' }
if (-not (Test-Path -LiteralPath $keyFile)) {
    Run-Tool (Join-Path $JavaHome 'bin\keytool.exe') @('-genkeypair','-keystore',$keyFile,'-storepass:env','PINHAO_SIGNING_PASSWORD','-keypass:env','PINHAO_SIGNING_PASSWORD','-alias','pinhao-dev','-dname','CN=Pinhao Development','-keyalg','RSA','-keysize','2048','-validity','10000','-noprompt')
}
$apk = Join-Path $distDir "Pinhao-$VersionName.apk"
Run-Tool (Join-Path $JavaHome 'bin\java.exe') @('-jar',(Join-Path $buildTools 'lib\apksigner.jar'),'sign','--ks',$keyFile,'--ks-key-alias','pinhao-dev','--ks-pass','env:PINHAO_SIGNING_PASSWORD','--key-pass','env:PINHAO_SIGNING_PASSWORD','--out',$apk,(Join-Path $buildDir 'aligned.apk'))
Run-Tool (Join-Path $JavaHome 'bin\java.exe') @('-jar',(Join-Path $buildTools 'lib\apksigner.jar'),'verify','--verbose',$apk)
Get-Item -LiteralPath $apk | Select-Object FullName,Length
