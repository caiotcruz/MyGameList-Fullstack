[CmdletBinding()]
param(
    [ValidateSet('Run','Test')][string]$Action='Run',
    [ValidateRange(1,65535)][int]$Port=9092,
    [ValidateRange(1,65535)][int]$ApiPort=8080,
    [ValidateRange(1,65535)][int]$WebPort=4200,
    [ValidateRange(0,65535)][int]$ManagementPort=0
)
$ErrorActionPreference='Stop'
$backend=Split-Path $PSScriptRoot -Parent
$dir=Join-Path $backend 'ops/monitor'
if ($ManagementPort -eq 0) {
    $ManagementPort=9091
    $file=Join-Path $backend '.env'
    if(Test-Path $file) {
        foreach($line in Get-Content $file -Encoding UTF8) {
            if($line -match '^\s*MANAGEMENT_PORT=(\d+)\s*$') { $ManagementPort=[int]$Matches[1] }
        }
    }
}
$exe='python'
$opts=@('-B','-X','utf8')
if(Get-Command py.exe -ErrorAction SilentlyContinue) { $exe='py.exe';$opts=@('-3')+$opts }
if(-not (Get-Command $exe -ErrorAction SilentlyContinue)){throw 'Instale Python 3.10 ou superior.'}
& $exe @opts -c 'import sys,sqlite3;sys.exit(int(sys.version_info<(3,10)))'
if($LASTEXITCODE -ne 0){throw 'Python 3.10 ou superior com SQLite e necessario.'}
if($Action -eq 'Test'){
    & $exe @opts (Join-Path $dir 'test_monitor.py')
} else {
    & $exe @opts (Join-Path $dir 'monitor.py') --port $Port --api $ApiPort --web $WebPort --management $ManagementPort
}
if($LASTEXITCODE -ne 0){throw 'Monitor encerrado com erro. Verifique a porta e a versao do Python.'}
