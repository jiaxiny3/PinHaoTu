param([string]$JavaHome = 'C:\Program Files\Java\jdk-17.0.1')
$ErrorActionPreference='Stop'
$testDir=Join-Path $PSScriptRoot 'build\tests'
New-Item -ItemType Directory -Force -Path $testDir | Out-Null
& (Join-Path $JavaHome 'bin\javac.exe') -encoding UTF-8 --release 8 -d $testDir (Join-Path $PSScriptRoot 'app\src\main\java\com\pinhao\app\LayoutEngine.java') (Join-Path $PSScriptRoot 'tests\LayoutEngineTest.java')
if($LASTEXITCODE -ne 0){throw 'Test compilation failed'}
& (Join-Path $JavaHome 'bin\java.exe') -cp $testDir com.pinhao.app.LayoutEngineTest
if($LASTEXITCODE -ne 0){throw 'Layout tests failed'}
& (Join-Path $JavaHome 'bin\javac.exe') -encoding UTF-8 --release 8 -cp $testDir -d $testDir (Join-Path $PSScriptRoot 'app\src\main\java\com\pinhao\app\EditorState.java') (Join-Path $PSScriptRoot 'tests\EditorStateTest.java')
if($LASTEXITCODE -ne 0){throw 'Editor tests compilation failed'}
& (Join-Path $JavaHome 'bin\java.exe') -cp $testDir com.pinhao.app.EditorStateTest
if($LASTEXITCODE -ne 0){throw 'Editor tests failed'}
