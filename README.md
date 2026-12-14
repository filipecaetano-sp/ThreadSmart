# ThreadSmart

Assistente Android (Kotlin + Android Views) para **revisar publicações do Threads com confirmação individual**.
Nenhuma curtida é feita sem a sua confirmação, e o aplicativo nunca tenta disfarçar automação nem contornar restrições.

**Entrega 0.4.0-preview:** consulte `docs/ENTREGA_0.4.md` para resultados independentes, mudanças e bloqueios. Não há APK nesta entrega.

## Status do projeto

| Fase | Conteúdo | Situação |
|------|----------|----------|
| 1 | Núcleo em Kotlin puro: máquina de estados, Account Guardian, detector de restrições PT/EN, classificador de curtidas, relevância, duplicatas, testes e CI | **Escrita; validada localmente; CI ainda não executado** |
| 2 | Session Manager, estatísticas, configurações, registro de eventos (núcleo) + Room e DataStore (módulo `:data`) | **Núcleo: 137 testes validados localmente. Módulo `:data`: escrito, NÃO compilado** |
| 3 | Pesquisa técnica, leitura da tela (núcleo), serviço de acessibilidade, painel flutuante, tela de consentimento e APK de depuração | **Núcleo: 162 testes validados localmente. Módulo `:app` (serviço, painel, tela): escrito, NÃO compilado, NÃO testado em aparelho** |
| 4 (preview) | Interface de 7 abas, indicadores e gráficos reais, histórico, diagnóstico local, laboratório de casos sintéticos e privacidade. | Código escrito; APK, visão computacional e validação instrumentada pendentes |

**APK:** o workflow do GitHub Actions gera um APK de depuração (`threadsmart-apk-debug`) do módulo `:app`, mas esse código
ainda não foi compilado nem testado em um aparelho. Veja `docs/PESQUISA_TECNICA.md` antes de instalar: o uso em contas
reais viola os termos da Meta e pode causar restrição da conta.

## Como rodar os testes

Requisitos: JDK 17 e 21 (Android CI usa 21) e Gradle 9.5.1 ou o GitHub Actions deste repositório.

```bash
# Núcleo em Kotlin puro (não precisa do Android SDK)
gradle -PsemAndroid=true :core:test

# Tudo, incluindo o módulo Android de dados (precisa do Android SDK, API 36)
gradle :data:assembleDebug :app:assembleDebug :data:lintDebug :app:lintDebug
```

O workflow `.github/workflows/ci.yml` roda os dois conjuntos em jobs separados a cada push e publica os relatórios.
Versões usadas: Kotlin 2.4.21, AGP 9.3.1, Gradle 9.5.1, KSP 2.3.10, Room 2.8.5, DataStore 1.2.0 (veja `gradle/libs.versions.toml`).

## Módulos da Fase 1 (`core/`)

| Pacote | Função |
|--------|--------|
| `modelo` | Confiança (0–100%), estados de curtida e evidências |
| `config` | Configurações centralizadas do reconhecimento e do Guardian |
| `reconhecimento` | Fusão das camadas semântica, visual e de modelo, com regras de segurança |
| `navegacao` | Máquina de estados com os 12 estados e transições seguras |
| `protecao` | Account Guardian e detector de restrições (PT/EN) |
| `inteligencia` | Relevância local, filtros e detecção de duplicatas |
| `sessao` | Session Manager: orquestra máquina de estados, Guardian, classificadores e registro |
| `estatisticas` | Indicadores e séries dos gráficos, calculados só a partir de eventos reais |
| `armazenamento` | Registro de eventos (sem texto de publicações) e porta de persistência |
| `acessibilidade` | Leitura da tela do Threads sobre uma árvore neutra: publicações, estado da curtida, carregamento, rolagem e diagnóstico |
| `util` | Normalização de texto (acentos, caixa, pontuação) |

Módulos Android: `data/` (Room e DataStore) e `app/` (serviço de acessibilidade, painel flutuante e tela de configuração inicial).

Mais detalhes em `docs/ARQUITETURA.md`, `docs/LIMITACOES.md` e `docs/RELATORIO_TESTES.md`.
