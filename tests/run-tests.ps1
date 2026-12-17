# Compiles the application together with the tests and runs both test suites.
# Usage (from the project root):  powershell -ExecutionPolicy Bypass -File tests\run-tests.ps1
# Results are printed and also written to tests\results\core-test-results.txt and ui-test-results.txt.
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$classes = "build\test-classes"
if (Test-Path $classes) { Remove-Item -Recurse -Force $classes }
New-Item -ItemType Directory -Force $classes, "tests\results" | Out-Null
$sources = @(Get-ChildItem src\main\java\timetable\*.java) + @(Get-ChildItem tests\src\timetable\*.java) | ForEach-Object { $_.FullName }
javac -encoding UTF-8 -d $classes $sources
if ($LASTEXITCODE -ne 0) { exit 1 }
$output = java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" -cp $classes timetable.CoreTest .
$core = $LASTEXITCODE
$output | Out-File -Encoding utf8 tests\results\core-test-results.txt
$output
$output = java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" -cp $classes timetable.UiTest .
$ui = $LASTEXITCODE
$output | Out-File -Encoding utf8 tests\results\ui-test-results.txt
$output
if ($core -ne 0 -or $ui -ne 0) { Write-Host "SOME TESTS FAILED"; exit 1 } else { Write-Host "ALL TESTS PASSED" }
