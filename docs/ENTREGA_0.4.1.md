# ThreadSmart 0.4.1-preview — revisão corretiva

## Base e evidências

Base: pacote 0.4.0-preview e correção Room publicada no commit 9d47de60bc78f462793225a590cf9d1569e2c975 (main). O CI desse commit foi concluído com sucesso (run 49391838771). A captura no aparelho confirmou instalação e painel sobre o Threads, mas mostrou zero publicações e mensagem de carregamento. Não foi fornecida a árvore de acessibilidade real; portanto a causa exata no aparelho não está demonstrada.

## Achados e correções

| Achado | Correção | Evidência |
| --- | --- | --- |
| Qualquer ProgressBar bloqueava o feed, inclusive mídia individual | Progresso isolado não bloqueia quando existe publicação identificada e visível; texto global de carregamento ou offline continua prioritário | Testes sintéticos |
| Eventos repetidos adiavam continuamente o mesmo Runnable | Um agendamento pendente por vez, com cancelamento explícito | Inspeção; validação Android pendente |
| Nó dentro dos limites da tela podia estar oculto para usuário | Considera isVisibleToUser na fração de visibilidade; mantém limiar original | Teste sintético |
| Painel não possuía fechamento | × encerra sessão ativa/pausada, limpa callbacks e estado pendente, remove painel; preferência persiste. Reabertura manual pela aba Início, sem iniciar sessão | Inspeção; validação Android pendente |
| Ao pausar/encerrar, callbacks e identificadores podiam sobreviver | Limpeza centralizada também em troca de janela, tela bloqueada, interrupção e revogação | Inspeção; validação Android pendente |
| Uma confirmação antiga poderia sobreviver a uma tela indisponível | Cancela ação pendente, exige retomada manual, revalida aviso e estado da tela no momento da confirmação; verifica vínculo da pós-condição | Inspeção; validação Android pendente |
| Estado de restrição podia ser trocado por encerramento normal | Preserva restrição ao fechar; não exibe encerramento normal nesse estado | Inspeção; validação Android pendente |
| Painel grande e sem feedback suficiente | Altura de conteúdo limitada, rolagem, emergência fixa, controles de tamanho/fechamento e mensagens por situação; diagnóstico numérico na aba Diagnóstico | Inspeção; validação Android pendente |
| Status de acessibilidade dependia da grafia do ComponentName | Normaliza o componente lido das configurações Android | Inspeção; validação Android pendente |

## Testes realizados

`bash tools/test-core-offline.sh`: Kotlin 1.9.0, JVM 17, JRE 21, compilação com -Werror; PASS=168 FAIL=0 (164 anteriores + 4 regressões). Executor local e kotlin-test; não equivale a CI Gradle nem a teste Android instrumentado.

Casos novos: progresso com publicação visível; prioridade dos avisos globais; progresso invisível; botão invisível não elegível para confirmação. A regra de confiança, confirmação individual e detecção de restrições não foi flexibilizada. Não foram adicionados mecanismos de evasão ou curtidas autônomas.

## Pendências reais

- O GitHub recusou a escrita pela integração (HTTP 403), e o ambiente local não resolve github.com. Não foi realizado commit/push desta versão. Gradle/Android SDK ausentes. Não há APK 0.4.1 compilado nesta entrega.
- O reconhecimento de publicações reais permanece dependente dos rótulos e da estrutura de acessibilidade expostos pelo Threads. A mensagem pode continuar indicando falta de controles reconhecidos; nesse caso, não há comprovação de que a versão resolve o problema no aparelho. Não usar coordenadas fixas ou classificação incerta para acionar curtidas.
- O botão fechar deixa a autorização de acessibilidade existente, mas interrompe a sessão e remove tarefas futuras do serviço; não pode desfazer uma ação já enviada ao sistema antes do fechamento. Para revogar a autorização, desative o serviço nas configurações Android.
- Testar fechamento em todos os estados, reabertura, mudança de app, bloqueio de tela, rotação, modo minimizado, escalas de fonte, mensagens de erro, leitura de telas sensíveis e gravação de histórico. Executar CI Android e lint antes de considerar a revisão instalável.
- Builds debug do CI podem usar chaves diferentes, impedindo instalação sobre a anterior. Não desinstale sem considerar a perda do histórico local; não desative o Play Protect para contornar bloqueios. Revisão de distribuição e assinatura estável permanecem pendentes.
- Não há garantia contra restrições da Meta, nem visão computacional real. A leitura de telas não deve ser confundida com funcionamento validado.
