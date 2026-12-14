# ThreadSmart 0.4.0-preview — entrega consolidada

## Estado

**Não há APK nesta entrega.** O código Android foi alterado, porém não compilado nem testado no dispositivo. Não é uma versão estável ou funcionalidade ponta a ponta validada. A versão 0.4.0-preview foi escolhida em vez de 1.0 justamente por esse motivo.

## Base e preservação

Os três ZIPs recebidos foram extraídos e comparados por caminho e conteúdo. A fase 3 contém todos os caminhos das fases 1 e 2, e foi usada como base cumulativa (63 arquivos originais, nenhum removido). Os módulos `:core`, `:data` e `:app` foram preservados. As regras de confirmação individual, os limites do Guardian e a classificação de curtidas não foram flexibilizados. Os testes originais não foram removidos. Não houve publicação em repositório externo.

## Alterações

- `PainelActivity`: novo painel de entrada, tema escuro roxo, sete abas. Início, estatísticas por período e barras a partir do histórico real, histórico sem texto ou identificadores, acesso à configuração original, diagnóstico local, exemplos sintéticos isolados e privacidade. Não há números reais inventados. O laboratório testa o classificador, não é um simulador completo de feed. O painel não aciona ações de terceiros.
- `MainActivity`: ajustes de bordas do sistema, controles desabilitados antes de consentir/carregar configurações, tratamento de erros de persistência, revogação antes de apagar histórico. Estilo e ícone atualizados.
- `ServicoDoThreadSmart`: checagem de consentimento na leitura, início, retomada e ações; cancelamento de tarefas e desativação do serviço após revogação; vigilância reiniciada após retomada; fechamento de sessão pausada durante desligamento. Diagnóstico limitado a sessão consentida e tela não sensível.
- `ConversorDeArvore`: campos marcados como senha não têm o texto, descrição ou filhos lidos. `DiagnosticoDeArvore`: ocultação de textos privados mesmo curtos; somente rótulos conhecidos de controles clicáveis são mostrados na saída padrão; tela com senha é recusada. Diagnósticos ainda contêm estrutura e identificadores de recursos de interface, não uma garantia de anonimato absoluto.
- `AccountGuardian`: importação explícita de `java.util.ArrayDeque`, compatível com JDK 17/Android, preservando fila FIFO e regras originais.
- Build: Kotlin 2.4.21, AGP 9.3.1, Gradle 9.5.1, demais bibliotecas originais, AndroidX habilitado. AGP e Gradle anteriores estavam fora da faixa de suporte integral declarada para KGP 2.4.21. O CI instala API 36 e Build Tools 36, roda JUnit, compila APK debug, verifica a assinatura com apksigner, publica artefato e executa lint. JDK 21 no job Android por problema conhecido de lint do AGP 9.3.1 com JDK 17. As versões foram escolhidas por compatibilidade documentada, não por build executado.

Referências técnicas de compatibilidade:
- https://kotlinlang.org/docs/gradle-configure-project.html
- https://developer.android.com/build/releases/agp-9-3-0-release-notes
- https://docs.gradle.org/9.5.1/release-notes.html

## Compilação Android — bloqueio real

No ambiente desta revisão, `gradle`, `sdkmanager`, `adb`, `aapt2` e `android.jar` não estavam disponíveis. Tentativas de acesso a services.gradle.org, dl.google.com e repo.maven.apache.org falharam por resolução de DNS. A pesquisa de repositórios GitHub conectados por ThreadSmart retornou lista vazia. Logo, a geração de APK por Gradle ou Actions não ocorreu. Não foi criado APK fictício, não houve push ou commit externo, e não foi feita assinatura de lançamento.

O próximo gate é executar o workflow `.github/workflows/ci.yml` em um repositório próprio. Ele publicará `threadsmart-apk-debug` se o build e a verificação da assinatura passarem. APK debug é apenas para teste e instalação manual; não substitui release assinado com chave estável. Mesmo um CI verde não prova compatibilidade com a versão real do Threads nem com HyperOS.

## Pendências

Visão computacional real, calibração em aparelho, testes instrumentados, validação da UI/rotas/permissões e persistência Android, feed simulado completo, revisão de lint, assinatura de lançamento. Restrições da plataforma continuam possíveis. Não há mecanismo para contornar bloqueios ou garantia de ausência de suspensão.

## Validação local

- Primeira compilação local encontrou incompatibilidade com a fila na versão Kotlin 1.9 disponível. Após importar `java.util.ArrayDeque`, os 162 testes originais passaram.
- Reexecução após os dois novos testes: `PASS=164 FAIL=0`. Compilador Kotlin 1.9.0, JDK 21, alvo JVM 17, `-Werror`, asserções reais de `kotlin-test.jar`, anotação e executor por reflexão incluídos em `tools/`. Não foi Gradle nem JUnit; não é teste Android.
- XML, TOML e YAML foram analisados sintaticamente. Isso não comprova compilação dos recursos ou do workflow.
