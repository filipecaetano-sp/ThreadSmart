# ThreadSmart

Assistente Android (Kotlin + Android Views) para **revisar publicações do Threads com confirmação individual**.
Nenhuma curtida é feita sem a sua confirmação, e o aplicativo nunca tenta disfarçar automação nem contornar restrições.

**Entrega 0.4.1-preview:** revisão corretiva de diagnóstico, carregamento, visibilidade e painel flutuante, sobre o commit `9d47de60bc78f462793225a590cf9d1569e2c975`. Consulte `docs/ENTREGA_0.4.1.md` para evidências e pendências.

A versão 0.4.0 foi compilada no GitHub Actions, passou nos testes e no lint Android e teve APK debug publicado. A validação em aparelho revelou que o painel abria, mas o detector permanecia em carregamento. A versão 0.4.1 tem correções no código e testes locais; a nova compilação e a validação em aparelho ainda são necessárias.

- Fechar (×): encerra sessão ativa ou pausada, cancela tarefas pendentes e oculta o painel, inclusive após reiniciar o serviço. Reabra pela tela inicial do ThreadSmart. Não revoga a permissão de acessibilidade do Android.
- Reanalisar tela: solicita uma leitura manual e apresenta mensagens de diagnóstico, sem executar interações externas.
- Avisos globais, restrições, incerteza, confirmação individual e limites do Guardian continuam preservados. A visão computacional e os testes instrumentados não estão implementados.

**APK:** o GitHub Actions publica `threadsmart-apk-debug` após compilar e verificar a assinatura. O APK debug é destinado a testes. O uso de acessibilidade em contas reais pode levar a restrições do Threads; os limites não oferecem proteção contra suspensão. Prefira o laboratório local ou um emulador, e mantenha o Play Protect ativo.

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
