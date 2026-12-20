$ErrorActionPreference = 'Stop'

# Use JAVA_HOME when set, otherwise look for the JDK on PATH.
if ($env:JAVA_HOME) {
    $javac = Join-Path $env:JAVA_HOME 'bin\javac.exe'
    $jar = Join-Path $env:JAVA_HOME 'bin\jar.exe'
} else {
    $javac = 'javac'
    $jar = 'jar'
}

$dist = Join-Path $PSScriptRoot 'dist'
$artifact = Join-Path $dist 'aircraft-server.jar'
$classes = Join-Path ([System.IO.Path]::GetTempPath()) ("aircraft-build-" + [guid]::NewGuid())
$sources = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'src\main\java') -Recurse -File -Filter '*.java'

New-Item -ItemType Directory -Path $dist -Force | Out-Null
New-Item -ItemType Directory -Path $classes | Out-Null
try {
    & $javac --release 17 -encoding UTF-8 -d $classes $sources.FullName
    if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }
    & $jar --create --file $artifact --main-class server.ServerMain -C $classes .
    if ($LASTEXITCODE -ne 0) { throw "jar failed with exit code $LASTEXITCODE" }
    Write-Host "Built $artifact"
} finally {
    # Delete only files directly generated under this build's temporary directory.
    $classFiles = Get-ChildItem -LiteralPath $classes -Recurse -File
    foreach ($file in $classFiles) {
        Remove-Item -LiteralPath $file.FullName
    }
    $classDirs = Get-ChildItem -LiteralPath $classes -Recurse -Directory | Sort-Object { $_.FullName.Length } -Descending
    foreach ($directory in $classDirs) {
        Remove-Item -LiteralPath $directory.FullName
    }
    Remove-Item -LiteralPath $classes
}
