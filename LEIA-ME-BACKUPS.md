# 4.9 | Backups locais e recuperação do MyGameList

Pacote incremental para a versão 4.5 no Windows com Docker Desktop (contêineres Linux). Extraia na raiz, preservando os arquivos que não estão no pacote. Não exige alteração do .env, do frontend ou do Java. Requer espaço para a cópia, o banco temporário com índices e as cópias anteriores. O primeiro build baixa a imagem e os pacotes do Debian.

## Instalação

Com o Docker Desktop aberto, entre na pasta do backend. Se o banco ainda não estiver na versão 4.5, execute primeiro scripts\Start-Local.ps1 e aguarde a inicialização. Não use docker compose down -v.

    cd .\mygamelist-backend
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 SelfTest
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Enable
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Status

SelfTest: cria uma imagem de teste e usa apenas dados sintéticos, sem rede no contêiner, sem volumes do projeto e sem .env. Esperado: PASS. Verifica restauração real, alteração da origem, chave errada, corrupção, esquema incompleto, agendamento, recuperação e retenção.

Enable: cria as chaves locais se for a primeira instalação, provisiona o login mgl_backup com SELECT nas tabelas e sequências públicas e cria uma cópia imediata. Só ativa a rotina após o teste de restauração passar. Espere “Restauracao isolada OK”, “Backup publicado” e “Ativado”. Executar Enable novamente reconstrói a imagem, reaplica as permissões e faz uma nova cópia. Refaça após alterações dos scripts ou recriação do banco.

O serviço backup não expõe portas. Usa o PostgreSQL 15 do Compose (postgres:5432/mygamelist), não DATABASE_URL. Não se aplica a uma futura hospedagem remota. O agendamento roda separado do Java enquanto Docker e PostgreSQL estiverem ativos. O primeiro status do Docker pode ser starting até a execução do healthcheck.

## Guarde a cópia e as chaves em locais distintos

    explorer.exe "$env:LOCALAPPDATA\MyGameList\backup"

- copies: cada pasta mgl-... contém database.age e manifest.json. Guarde a pasta inteira sem renomear. Os nomes usam UTC. Copie periodicamente as pastas publicadas para outro disco ou armazenamento externo protegido.
- keys: identity.agekey e signing são indispensáveis para recuperar as cópias. O arquivo reader contém a credencial do leitor local. Guarde uma cópia segura da pasta keys separada dos arquivos de backup, por exemplo em um cofre criptografado. Não compartilhe nem envie ao Git. Sem as chaves originais os backups não poderão ser recuperados.
- enabled: marcador para Start-Local.ps1. Não é uma chave. Use uma instalação por perfil do Windows. Não sincronize a pasta ativa entre máquinas.
- Os arquivos ficam fora do volume PostgreSQL. Uma falha no disco ainda pode atingir dados e backups locais ao mesmo tempo. O pacote não envia dados para a nuvem.

## Funcionamento e manutenção

O serviço verifica a cada 5 minutos se já se passaram 24 horas desde a última cópia bem-sucedida, manual ou automática. Ao retornar de uma parada, executa a cópia pendente. Não há cópias durante o desligamento do computador. O Docker tenta reiniciar o serviço ativo; se o contêiner foi removido, Start-Local.ps1 o recria quando o marcador existe. Iniciar o Java só pela IDE não recria contêiner removido.

O pg_dump usa um snapshot compartilhado com a contagem de todas as tabelas públicas. A saída é encaminhada ao age sem gravar o dump aberto no host. O manifesto autenticado inclui SHA-256 da cópia e uma assinatura das contagens. Antes de publicar, a rotina decifra e executa pg_restore em outro cluster temporário, confere as tabelas, número de linhas, colunas essenciais e índices inválidos. Durante o teste, os dados restaurados existem em claro no espaço temporário do contêiner. O teste não compara cada valor individual e não substitui validar a aplicação.

Após uma publicação válida, elimina cópias locais com mais de 14 dias, mantendo pelo menos as duas mais recentes. Cópias manuais entram na mesma regra. Se a rotina parar ou falhar, a limpeza também para. Não há expiração automática de cópias externas. Pastas .pending- são temporárias, nunca backups publicados.

    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Now
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Verify
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Status
    docker compose --profile backup logs --tail 60 backup

Now cria outra cópia e testa. Verify restaura novamente a última em um cluster descartável; para escolher uma anterior, acrescente -Id seguido do nome completo exibido em Status. Verify não publica outra cópia. Antes de uma migração, use Now e aguarde a conclusão.

Em caso de falha ou idade superior a 26 horas, confira o healthcheck e os logs. Veja se Docker e postgres estão rodando, se há espaço em disco, se as chaves estão presentes e se o banco foi inicializado. Se houver erro de acesso à pasta local, confira o compartilhamento de arquivos do Docker Desktop. BlockingIOError indica outra operação em curso. Não exclua a pasta keys nem altere a assinatura do manifesto. Se houver corrupção, preserve a cópia para diagnóstico e teste outra anterior pelo ID.

Para interromper o agendamento mantendo os arquivos:

    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Disable

Disable não revoga o login de leitura. Para desativá-lo também, com postgres em execução, use:

    docker compose exec -T postgres psql -U postgres -d postgres -c "ALTER ROLE mgl_backup NOLOGIN"

Se o desativou manualmente, execute ALTER ROLE mgl_backup LOGIN antes de reativar com Enable.

## Recuperação após incidente

Para um teste comum use Verify. Recover cria um banco persistente adicional e exige espaço para ele. Nunca troca automaticamente o banco principal.

1. Pare a API e os workers. Preserve as cópias externas. Se o banco atual ainda estiver íntegro, tire outra cópia antes de intervir. Desative o agendamento durante o incidente.
2. Em outra máquina, disponha do projeto, Docker, .env com a senha administrativa da instância atual, chaves originais e pasta da cópia na mesma estrutura de LOCALAPPDATA. Não use Enable em um banco vazio para tentar recuperar. Caso necessário, rode docker compose --profile backup build backup. Não substitua suas chaves existentes.
3. Consulte Status e escolha o ID da cópia. Substitua o valor abaixo pelo ID real:

    $id = 'mgl-20261222T120000Z-12345678'
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Verify -Id $id
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Backup.ps1 Recover -Id $id

4. Aguarde “Recuperacao concluida”. Somente Recover passa a senha administrativa do .env ao processo de recuperação. Após o teste isolado, ele cria mgl_recovered_... com nome aleatório e acesso público revogado. Não sobrescreve mygamelist. A cópia recuperada descarta e-mails pendentes e códigos de verificação, redefinição e exclusão, e incrementa a versão dos tokens. Em caso de falha intermediária, não utilize um banco parcialmente restaurado.
5. Confira os dados usando o nome impresso pelo script, por exemplo:

    $banco = 'mgl_recovered_SUBSTITUA'
    docker compose exec -T postgres psql -U postgres -d $banco -c "SELECT count(*) FROM tb_users"
    docker compose exec -T postgres psql -U postgres -d $banco -c "SELECT count(*) FROM tb_user_game_list"

6. Antes de recolocar em serviço, reconcilie exclusões de conta, bloqueios, mudanças de senha e sanções ocorridas após o snapshot. Planeje a rotação de JWT_SECRET, verifique ADMIN_OWNER_ID e permissões da equipe. Não reaproveite indiscriminadamente filas antigas. O dump lógico não inclui logins e permissões do cluster, Redis, RabbitMQ, .env, código ou arquivos externos.
7. A promoção para produção é uma operação manual separada. Mantenha a API parada. Guarde o banco original, revise conexões abertas e defina uma janela de troca. Os scripts locais fixam o nome mygamelist; alterar apenas DATABASE_URL não redireciona migrações e backups. Após a troca controlada de nomes por um administrador, reaplique scripts\Provision-Runtime.ps1 no banco mygamelist, use Start-Local.ps1, valide as funções da aplicação e execute Enable novamente. Aplique as mesmas regras de retenção aos bancos auxiliares e cópias externas.
