# Relatório de testes — Fases 1 a 3

## Como foi validado

O ambiente de desenvolvimento não alcançava o Google Maven nem o Maven Central, então o Gradle/JUnit não rodaram.
A validação local foi feita assim:

- compilação com `kotlinc 2.4.21` e `-Werror` (avisos viram erros), código principal e testes;
- execução por um executor improvisado, com uma versão mínima da API `kotlin.test` (anotação `@Test`, `assertEquals`,
  `assertTrue`, `assertFalse`, `assertNull`, `assertFailsWith`, `fail`);
- verificação do executor: um teste que deve falhar foi reportado como falha;
- teste de mutação: ao enfraquecer a regra "hipótese só visual não gera ação", o teste correspondente falhou.

**Resultado local (núcleo): 162 testes, 162 aprovados.** Os módulos `:data` e `:app` (Room, DataStore, serviço, painel e tela) não foram compilados nem testados.

**Isto não substitui o CI.** O resultado oficial é o do workflow do GitHub Actions (JUnit 5 real), ainda não executado.

## Cobertura por área

| Área | Testes | O que cobre |
|------|--------|-------------|
| ClassificadorCurtida | 15 | Já curtida, não curtida, conflito, só visual, baixa confiança, repetida, indisponível, configuração |
| MaquinaDeEstados | 13 | Fluxo completo, confirmação só após solicitação, restrição, pausa/retomada, encerramento, concorrência (6 threads) |
| AccountGuardian | 23 | Limites por sessão e diários, pausas, restrição, emergência, falhas por categoria, interface inesperada, loops, virada do dia, sessão simulada de 200 mil passos |
| DetectorRestricoes | 8 | Avisos PT/EN, acentos e caixa, falsos positivos, conteúdo de publicações ignorado |
| ClassificadorRelevancia | 15 | Pontuação, categorias, bloqueios, spam, idioma, repetidas, feedback |
| DetectorDuplicatas | 8 | Texto, similaridade, id, limite de memória |
| GerenciadorDeSessao | 34 | Fluxo de curtida, reverificação, modos, já curtida, incerta, falhas, limites, restrição, emergência, pausas, saída do Threads, navegação, laboratório, privacidade do texto, simulação de 20 mil ações com invariantes de segurança |
| Repositório e estatísticas | 10 | Repositório em memória, resumo por tipo de evento, tempo de sessões, laboratório fora dos dados reais, séries diária/semanal/mensal, ausência de dados inventados |
| AcessibilidadeTest | 20 | Extração de publicações (PT/EN), pacote fora do alvo, campo de senha, curtir comentário, botão cortado/desabilitado, conflito de estado, avisos ao lado de uma publicação única, id estável, situação da tela, rolagem, pós-condição, diagnóstico |
| ConfiguracoesApp e codificador de perfil | 6 | Validação e ida e volta de categorias com caracteres especiais |
| CodificadorDeConfiguracoes | 10 | Ida e volta, tipos errados, enums desconhecidos, grupo corrompido, valores ausentes |

Um bug real foi encontrado por teste na Fase 2 (e dois buracos de projeto foram fechados na Fase 3: contadores diários e restrição que não sobreviviam ao encerramento do processo): um acerto de reconhecimento zerava a contagem de falhas de
toque, impedindo a interrupção por falhas consecutivas. Corrigido com contadores separados por categoria.

## O que os testes da Fase 3 NÃO provam

Eles usam árvores de tela **inventadas** que seguem as hipóteses do projeto. Não provam que o Threads real expõe
esses rótulos nem essa estrutura. A validação real depende do diagnóstico no aparelho.

## Itens do prompt ainda SEM teste (dependem da Fase 4 e de aparelho)

Corações vermelhos/não preenchidos, temas claro/escuro, elementos parcialmente visíveis, ausência de conexão, internet lenta,
resoluções, orientação, revogação de permissões, encerramento do serviço, bloqueio de tela, cliques incorretos,
consumo de memória e testes instrumentados. Nenhum deles deve ser considerado aprovado.
