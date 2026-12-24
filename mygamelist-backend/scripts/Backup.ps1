[CmdletBinding()]
param(
    [Parameter(Position=0)]
    [ValidateSet('Enable','Resume','Disable','Now','Verify','Status','Recover','SelfTest')]
    [string]$Action = 'Status',
    [ValidatePattern('^(latest|mgl-[0-9]{8}T[0-9]{6}Z-[a-f0-9]{8})$')]
    [string]$Id = 'latest'
)
$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot -Parent
$root = Join-Path $env:LOCALAPPDATA 'MyGameList/backup'
$copies = Join-Path $root 'copies'
$keys = Join-Path $root 'keys'
$marker = Join-Path $root 'enabled'
$previous = $env:MGL_BACKUP_ROOT
function Compose {
    & docker compose --env-file .env --profile backup @args
    if ($LASTEXITCODE -ne 0) { throw "Docker Compose falhou ($LASTEXITCODE). Consulte os logs acima." }
}
Push-Location $backend
try {
    $env:MGL_BACKUP_ROOT = $root.Replace('\','/')
    if ($Action -eq 'SelfTest') {
        docker build -t mygamelist-restore-test:local ./ops/backup
        if ($LASTEXITCODE -ne 0) { throw 'Falha no build de teste.' }
        docker run --rm --network none --cap-drop ALL --entrypoint python3 mygamelist-restore-test:local /opt/test_restore.py
        if ($LASTEXITCODE -ne 0) { throw 'Falha no teste isolado.' }
        return
    }
    if ($Action -eq 'Disable') {
        Compose stop -t 120 backup
        if (Test-Path $marker) { Remove-Item -LiteralPath $marker }
        Write-Host 'Agendamento desativado. Copias e chaves mantidas.'
        return
    }
    if ($Action -eq 'Status') {
        Write-Host "Pasta: $copies"
        Write-Host "Inicio automatico habilitado: $(Test-Path $marker)"
        Compose ps -a backup
        if (Test-Path $copies) {
            Get-ChildItem -LiteralPath $copies -Directory -Filter 'mgl-*' |
                Sort-Object Name -Descending | Select-Object -ExpandProperty Name
            $state = Join-Path $copies 'status.json'
            if (Test-Path $state) {
                $last = Get-Content $state -Raw | ConvertFrom-Json
                Write-Host "Ultima tentativa: $([DateTimeOffset]::FromUnixTimeSeconds($last.at).LocalDateTime) OK=$($last.ok)"
                if (-not $last.ok -or [DateTimeOffset]::UtcNow.ToUnixTimeSeconds() - $last.at -gt 93600) {
                    Write-Warning 'Backup atrasado ou com falha. Confira os logs e execute Now.'
                }
            }
        }
        return
    }
    if ($Action -eq 'Resume') {
        if (Test-Path $marker) { Compose up -d --no-deps backup }
        return
    }
    if ($Action -eq 'Enable') {
        New-Item -ItemType Directory -Force -Path $keys,$copies | Out-Null
        Compose build backup
        Compose up -d --wait postgres
        $mount = $keys.Replace('\','/') + ':/init'
        Compose run --rm --no-deps -T -v $mount backup init
        $env:MGL_READER_PASSWORD = [IO.File]::ReadAllText((Join-Path $keys 'reader')).Trim()
        try {
            if ($env:MGL_READER_PASSWORD -notmatch '^[0-9a-f]{64}$') { throw 'Credencial do leitor invalida.' }
            Compose cp ops/backup/reader.sql postgres:/tmp/mgl-reader.sql
            Compose exec -T -e MGL_READER_PASSWORD postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/mgl-reader.sql
        } finally { Remove-Item Env:MGL_READER_PASSWORD -ErrorAction SilentlyContinue }
        Compose run --rm --no-deps -T backup now
        Compose up -d --no-deps backup
        New-Item -ItemType File -Path $marker -Force | Out-Null
        Write-Host "Ativado. Copias: $copies"
        Write-Host "Guarde uma copia das chaves em local seguro separado: $keys"
        return
    }
    foreach ($file in @('identity.agekey','signing')) {
        if (-not (Test-Path (Join-Path $keys $file))) { throw 'Chaves ausentes. Restaure a pasta keys original ou execute Enable na primeira instalacao.' }
    }
    if ($Action -eq 'Recover') {
        if ($Id -eq 'latest') { throw 'Informe -Id com o identificador exato exibido por Status.' }
        # Recovery is the only job with admin access. Never send the secret on the command line.
        $entry = Get-Content .env -Encoding UTF8 | Where-Object { $_ -match '^\s*DATABASE_PASSWORD=' } | Select-Object -Last 1
        if (-not $entry) { throw 'DATABASE_PASSWORD ausente no .env.' }
        $env:MGL_RECOVERY_PASSWORD = ($entry -split '=',2)[1].Trim()
        try {
            Compose up -d --wait postgres
            Compose run --rm --no-deps -T -e MGL_RECOVERY_PASSWORD backup recover $Id
        } finally { Remove-Item Env:MGL_RECOVERY_PASSWORD -ErrorAction SilentlyContinue }
        return
    }
    if ($Action -eq 'Verify') { Compose run --rm --no-deps -T backup verify $Id }
    if ($Action -eq 'Now') { Compose run --rm --no-deps -T backup now }
} finally {
    $env:MGL_BACKUP_ROOT = $previous
    Pop-Location
}
