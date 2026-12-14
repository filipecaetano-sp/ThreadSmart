# 0.4.1-preview — correções de estabilidade e painel

- Corrige tratamento de progresso de mídia versus carregamento global, considera visibilidade real do nó e preserva bloqueio por avisos explícitos.
- Evita adiamento indefinido da análise por eventos repetidos; distingue ausência de janela, ausência de controles, publicação sem ID e publicação não visível.
- Fechamento × encerra sessão e cancela tarefas; reabertura explícita pela aba Início. Mantém restrição pendente, sem reativar sessão automaticamente.
- Painel com altura limitada, conteúdo rolável, botão de emergência fora da rolagem, rótulos de acessibilidade, cores de estado e arraste limitado.
- Suspende e cancela autorizações pendentes diante de tela indisponível; revalida restrição, carregamento e visibilidade na confirmação individual.
- Diagnóstico numérico local e quatro testes de regressão. Compilação Android e testes em dispositivo pendentes.

# 0.4.0-preview — consolidação

- Painel Android Views, sete seções, gráficos reais, histórico sem conteúdo e laboratório isolado.
- Ajustes da cadeia Kotlin/AGP/Gradle, AndroidX, CI e verificação de APK de depuração.
- Consentimento e revogação, proteção dos diagnósticos, retomada da vigilância de janela.
- APK, visão computacional e validação Android permanecem pendentes.

# Histórico de alterações

## 0.3.0 — Fase 3 (leitura da tela, serviço e painel)
- Pesquisa técnica (Meta/Threads, Google Play, Android 13+, HyperOS): ver `docs/PESQUISA_TECNICA.md`.
- Núcleo: extração de publicações, estado da curtida, situação da tela, planejador de rolagem, verificação de
  pós-condição, diagnóstico de árvore e política de interação (toque e rolagem assistidos desligados por padrão).
- Núcleo: restauração dos contadores diários e da restrição pendente; `desistirDaCurtida` sem contar falha.
- Módulo Android `:app` (serviço de acessibilidade, painel flutuante, tela de consentimento), ainda não compilado.
- CI gera o APK de depuração. Núcleo: 162 testes.

## 0.2.0 — Fase 2 (sessões, estatísticas e persistência)
- Session Manager com reverificação antes de curtir, modos de funcionamento e registro de eventos.
- Agregador de estatísticas (resumo e séries diária, semanal e mensal), sem dados fictícios.
- Configurações centralizadas e conversão testada para o DataStore.
- Módulo Android `:data` com Room e DataStore (escrito, ainda não compilado).
- Guardian: falhas de reconhecimento e de ação agora são contadas separadamente (bug encontrado por teste).
- Atualização das versões para Kotlin 2.4.21, Gradle 9.8.2 e AGP 9.5.3; catálogo `libs.versions.toml`.
- CI em dois jobs (núcleo e módulos Android). Núcleo: 137 testes.

## 0.1.0 — Fase 1 (núcleo)
- Estrutura Gradle Kotlin DSL com o módulo `:core` (Kotlin/JVM).
- Confiança 0–100%, classificador de curtidas com regras de segurança.
- Máquina de estados com 12 estados e cancelamento de tarefas.
- Account Guardian: limites de sessão e diários, pausas, falhas, mudanças inesperadas, loops, emergência,
  restrição e reinício autorizado.
- Detector de restrições PT/EN, classificador de relevância local, filtros e detector de duplicatas.
- 78 testes unitários e workflow de CI do GitHub Actions.
