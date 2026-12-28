$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Load-Env.ps1"
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    docker compose --env-file .env up -d --wait --wait-timeout 180
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao iniciar infraestrutura.' }
    docker compose --env-file .env cp scripts/001_mail_outbox.sql postgres:/tmp/001_mail_outbox.sql
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao.' }
    docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/001_mail_outbox.sql
    if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao. Backend nao iniciado.' }
    $hasUsers = docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -tAc "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='public' AND table_name='tb_users'"
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao verificar schema existente.' }
    $schemaCount = ($hasUsers -join '').Trim()
    if ($schemaCount -notin @('0', '1')) { throw 'Resposta inesperada ao verificar schema. Backend nao iniciado.' }
    if ($schemaCount -eq '1') {
        docker compose --env-file .env cp scripts/003_themes_text.sql postgres:/tmp/003_themes_text.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de temas e textos.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/003_themes_text.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de temas e textos.' }
        docker compose --env-file .env cp scripts/004_recommendations_themes.sql postgres:/tmp/004_recommendations_themes.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de recomendacoes.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/004_recommendations_themes.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de recomendacoes.' }
        docker compose --env-file .env cp scripts/005_security.sql postgres:/tmp/005_security.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de seguranca.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/005_security.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de seguranca.' }
        docker compose --env-file .env cp scripts/007_game_privacy_platform.sql postgres:/tmp/007_game_privacy_platform.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de privacidade e plataformas.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/007_game_privacy_platform.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de privacidade e plataformas.' }
        docker compose --env-file .env cp scripts/008_profile_platforms.sql postgres:/tmp/008_profile_platforms.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de plataformas do perfil.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/008_profile_platforms.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de plataformas do perfil.' }
        docker compose --env-file .env cp scripts/009_google.sql postgres:/tmp/009_google.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao do Google.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -v ON_ERROR_STOP=1 -f /tmp/009_google.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao do Google.' }
        docker compose --env-file .env cp src/main/resources/db/010_custom_lists.sql postgres:/tmp/010_custom_lists.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de listas.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/010_custom_lists.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de listas.' }
        docker compose --env-file .env cp src/main/resources/db/011_feed.sql postgres:/tmp/011_feed.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao do feed.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/011_feed.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao do feed.' }
        docker compose --env-file .env cp src/main/resources/db/012_content.sql postgres:/tmp/012_content.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de conteudo.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/012_content.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de conteudo.' }
        docker compose --env-file .env cp src/main/resources/db/013_admin.sql postgres:/tmp/013_admin.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de administracao.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/013_admin.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de administracao.' }
        docker compose --env-file .env cp src/main/resources/db/014_sanctions.sql postgres:/tmp/014_sanctions.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de sancoes.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/014_sanctions.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de sancoes.' }
        docker compose --env-file .env cp src/main/resources/db/015_account_deletion.sql postgres:/tmp/015_account_deletion.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de exclusao de conta.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/015_account_deletion.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de exclusao de conta.' }
        docker compose --env-file .env cp src/main/resources/db/016_legal.sql postgres:/tmp/016_legal.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao dos termos.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/016_legal.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao dos termos.' }
        docker compose --env-file .env cp src/main/resources/db/017_avatars.sql postgres:/tmp/017_avatars.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de avatares.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/017_avatars.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de avatares.' }
        docker compose --env-file .env cp src/main/resources/db/018_steam.sql postgres:/tmp/018_steam.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao de Steam.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/018_steam.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao de Steam.' }
        docker compose --env-file .env cp src/main/resources/db/019_social_steam.sql postgres:/tmp/019_social_steam.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao copiar migracao social Steam.' }
        docker compose --env-file .env exec -T postgres psql -U postgres -d mygamelist -1 -v ON_ERROR_STOP=1 -f /tmp/019_social_steam.sql
        if ($LASTEXITCODE -ne 0) { throw 'Falha na migracao social Steam.' }
    }
    if ($env:LOCALAPPDATA -and (Test-Path (Join-Path $env:LOCALAPPDATA 'MyGameList/backup/enabled'))) {
        try { & "$PSScriptRoot/Backup.ps1" Resume }
        catch { Write-Warning "Backup automatico nao iniciou: $_" }
    }
    & ./mvnw.cmd spring-boot:run
} finally { Pop-Location }
