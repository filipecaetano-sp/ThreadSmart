# Arquitetura (Fases 1 a 3)

O núcleo é um módulo Kotlin/JVM puro, sem dependência do Android, para que as regras críticas
de segurança possam ser testadas rapidamente e em qualquer máquina. As próximas fases o consomem
a partir do módulo `:app` (Android).

## Regras de segurança implementadas

1. **Curtida só com confirmação.** A máquina de estados só chega a `USER_CONFIRMED` a partir de
   `AWAITING_CONFIRMATION`, e `AWAITING_CONFIRMATION` só é alcançado a partir de `POST_DETECTED`.
2. **Nunca agir só pelo visual.** `ClassificadorCurtida` marca como incerta toda hipótese de
   "não curtida" apoiada em uma única fonte visual ou de modelo.
3. **Conflito vira incerteza.** Se as camadas discordam, nada é sugerido.
4. **Restrição trava tudo.** `RESTRICTION_DETECTED` e `ERROR` só saem com `Reiniciar(autorizadoPeloUsuario = true)`;
   o `AccountGuardian` ainda exige a confirmação de que a conta foi verificada nos canais oficiais.
5. **Sessões limitadas.** Limites por sessão, por dia, pausas programadas, falhas consecutivas,
   mudanças inesperadas de interface e prevenção de loops.
6. **Sem reinício automático.** Toda sessão nova exige autorização do usuário.
7. **Alertas só de diálogos.** O detector de restrições ignora texto de publicações de terceiros.

## Observações de projeto

- A máquina de estados usa `synchronized` e ouvintes simples. A UI (Fase 3) a envolverá em `StateFlow`.
- O relógio é injetável (`Relogio`), o que permite simular sessões longas nos testes.
- Os limites padrão do Guardian são conservadores, mas são apenas limites de revisão e não garantem
  proteção contra restrições da plataforma.

## Fase 2

### Session Manager (`sessao/GerenciadorDeSessao`)
Única porta de entrada para as ações. Regras adicionais aplicadas aqui:

- **Reverificação antes do toque.** `confirmarCurtida` exige evidências capturadas no momento da confirmação e
  as classifica de novo. Se a publicação já aparece curtida, mudou ou ficou incerta, a curtida é cancelada
  (impede curtir/descurtir por engano).
- **Modo observador** não permite revisão de curtida nem navegação.
- **Falhas contadas por categoria** (reconhecimento e ação): acertar o reconhecimento não apaga falhas de toque.
- **Saída do Threads, bloqueio de tela ou troca de app** suspendem a sessão e cancelam a confirmação pendente.
- **Dados do laboratório** são marcados com `OrigemDados.LABORATORIO` e ficam fora das estatísticas reais.

### Privacidade do histórico
Os eventos guardam apenas identificador opaco da publicação, números (confiança e relevância), a categoria e o
tipo do evento. **O texto das publicações nunca é gravado** (há teste para isso).

### Persistência (módulo `:data`)
- `RepositorioRoom`: escritas enfileiradas em uma thread própria (não bloqueiam o serviço de acessibilidade),
  leituras na mesma fila (sempre veem as escritas anteriores).
- `RepositorioDeConfiguracoes`: DataStore de preferências. Toda a conversão e validação fica em
  `CodificadorDeConfiguracoes` (no núcleo, testado). Dados corrompidos voltam ao padrão, por grupo.

## Fase 3

### Leitura da tela (`core/acessibilidade`, testada)
A camada Android converte a árvore real para `NoDeInterface` (cópia sem dependência do Android) e o núcleo faz o resto:
- `ExtratorDePublicacoes`: cada botão de curtir define uma publicação (contêiner = maior ancestral, abaixo da raiz,
  com um único botão). Só lê o pacote do Threads e ignora telas com campo de senha. O identificador é um hash do texto
  normalizado, estável entre rolagens. Botões de curtir comentários são excluídos.
- Evidências semânticas por rótulo (PT/EN) e por estado marcado/selecionado; botão cortado ou desabilitado vira
  "indisponível"; contradições viram incerteza.
- `DetectorDeSituacaoDaTela` (carregando/sem conexão), `PlanejadorDeRolagem` (gesto determinístico, sem aleatoriedade),
  `VerificadorDePoscondicao` (confere na tela se a curtida aconteceu) e `DiagnosticoDeArvore` (relatório com textos longos
  omitidos, para calibrar os rótulos).
- `PoliticaDeInteracao`: por padrão o app só orienta; toque e rolagem pelo app são opcionais.

### Aplicativo Android (`app/`, NÃO compilado)
- `ServicoDoThreadSmart`: só lê a janela quando o primeiro plano é o Threads e há sessão ativa. Avisos de restrição são
  buscados apenas fora das publicações. Pausa a sessão ao sair do Threads, bloquear a tela ou ser interrompido.
  A marca de restrição pendente sobrevive ao encerramento do processo; os contadores diários são restaurados do histórico.
- `PainelFlutuante`: Views simples na janela de sobreposição do próprio serviço (não exige "sobrepor a outros apps");
  arrastável, minimizável e com três tamanhos.
- `MainActivity`: aviso de uso com consentimento, passo a passo de permissões/HyperOS, modo e interações opcionais.
