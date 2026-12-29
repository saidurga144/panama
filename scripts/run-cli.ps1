param([Parameter(ValueFromRemainingArguments = $true)][string[]]$CliArgs)
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    & mvn -q compile dependency:build-classpath '-Dmdep.outputFile=target/cli-classpath.txt'
    if ($LASTEXITCODE -ne 0) { throw 'Maven compilation failed.' }
    $classpath = 'target/classes;' + (Get-Content target/cli-classpath.txt -Raw).Trim()
    & java --add-modules=jdk.incubator.vector --enable-native-access=ALL-UNNAMED -cp $classpath com.panamatrix.App @CliArgs
    if ($LASTEXITCODE -ne 0) { throw "CLI exited with code $LASTEXITCODE." }
} finally { Pop-Location }
