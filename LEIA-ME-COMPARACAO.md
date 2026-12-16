# MyGameList · Comparação de perfis

Atualização incremental para o commit 97d8cc4 (Google). Pare os servidores e extraia na raiz do repositório, mesclando as duas pastas. Se editou os arquivos desde esse commit, confira o diff antes de substituí-los. O guia e as imagens de exemplo não precisam entrar no commit. Não há migração, dependências novas ou mudanças de .env.

## Rodar (PowerShell)

Docker Desktop aberto. Terminal 1 na raiz:

    cd .\mygamelist-backend
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Start-Local.ps1

Terminal 2 na raiz:

    cd .\mygamelist-frontend
    npm.cmd start

Acesse http://localhost:4200 e abra outro perfil. Clique em Comparar perfis, ao lado de Enviar mensagem. Não é preciso seguir a pessoa. A consulta só ocorre ao abrir o painel. Esc fecha a janela.

## Como interpretar

A API GET /users/{id}/comparison compara o usuário autenticado com o perfil da URL. Apenas registros públicos com status definido, exceto PLAN_TO_PLAY. Notas 0 ou nulas não são avaliações. A consulta usa o catálogo local, sem chamar a RAWG. A porcentagem é um índice de afinidade, não uma probabilidade estatística.

| Critério | Peso | Pontos de 0 a 100 |
|---|---:|---|
| Notas | 45 | 100 × (1 − média das diferenças absolutas / 9), escala de 1 a 10 |
| Gêneros | 30 | 100 × soma dos mínimos das frequências relativas de cada gênero. Cada jogo com gêneros divide uma unidade igualmente entre eles. |
| Biblioteca | 15 | 200 × quantidade em comum / soma dos tamanhos das duas bibliotecas elegíveis |
| Favorito | 10 | 100 se coincidem e 0 se diferentes, apenas quando ambos estão disponíveis |

Cada critério é arredondado antes da média ponderada. O divisor é a soma dos pesos disponíveis. Exemplo das prévias simuladas: (89×45 + 85×30 + 30×15 + 100×10) / 100 = 80,05 → 80%. Com menos de 3 avaliações em comum, não há percentual geral. De 3 a 9, o painel marca “Estimativa inicial”. Os três gêneros exibidos são os que mais contribuem para a interseção.

## Conferência manual

1. Use dois perfis ativos. Compare sem jogos em comum, depois dê notas a dois jogos iguais. A lista deve aparecer sem percentual.
2. Dê nota ao terceiro jogo nos dois perfis. Confira o percentual nos dois sentidos e a inversão das colunas. Expanda a explicação.
3. Oculte um dos três, feche e reabra a comparação. O título deve sair e o percentual desaparecer. Desoculte para restaurar. Repita com Planejo jogar.
4. Confira os filtros por diferença de nota, Exibir mais com 9 jogos, links, teclado e tema. Bloqueie uma das contas e confira a indisponibilidade nos dois sentidos.

## Testes opcionais

Em mygamelist-backend:

    . .\scripts\Load-Env.ps1
    .\mvnw.cmd '-Dtest=ProfileComparisonTest' test
    powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Test-Critical.ps1

O último comando usa o banco isolado mygamelist_critical_tests, com esquema descartável.

Em mygamelist-frontend:

    npm.cmd test -- --watch=false
    npm.cmd run build

Commit: feat(profile): adiciona comparação de perfis e afinidade entre jogadores
