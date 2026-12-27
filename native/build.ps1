$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$build = Join-Path $root 'build'
New-Item -ItemType Directory -Force -Path $build | Out-Null
$cl = Get-Command cl.exe -ErrorAction SilentlyContinue
if ($cl) {
    $setup = ''
} else {
    $vswhere = Join-Path ${env:ProgramFiles(x86)} 'Microsoft Visual Studio\Installer\vswhere.exe'
    if (!(Test-Path -LiteralPath $vswhere)) { throw 'Install Visual Studio Build Tools with the C++ workload.' }
    $vs = & $vswhere -latest -products '*' -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
    if (!$vs) { throw 'Visual Studio C++ build tools were not found.' }
    $vcvars = Join-Path $vs 'VC\Auxiliary\Build\vcvars64.bat'
    if (!(Test-Path -LiteralPath $vcvars)) { throw 'The x64 compiler environment was not found.' }
    $setup = "call `"$vcvars`" >nul && "
}
Push-Location $build
try {
    $command = $setup + 'cl /nologo /O2 /LD /fp:precise ..\financial_math.c /link /OUT:financial_math.dll'
    & cmd.exe /d /c $command
    if ($LASTEXITCODE -ne 0) { throw "C compilation failed with exit code $LASTEXITCODE" }
    if (!(Test-Path -LiteralPath 'financial_math.dll')) { throw 'The DLL was not produced.' }
    Write-Host "Built $(Join-Path $build 'financial_math.dll')"
} finally {
    Pop-Location
}
