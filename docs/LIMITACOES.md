# Limitações reais — histórico das fases 1 a 3

> Para o estado atual, consulte `ENTREGA_0.4.md`. As notas históricas abaixo não representam todas as funcionalidades atuais.

- **Não há APK.** O módulo Android ainda não foi escrito.
- **O CI ainda não foi executado.** Não havia repositório conectado nem acesso do ambiente de desenvolvimento
  ao Google Maven/Maven Central, então o Gradle não pôde ser rodado ali. A validação local usou o compilador
  Kotlin 2.2.0 com um executor de testes improvisado (veja `docs/RELATORIO_TESTES.md`).
- **Módulos `:app` e `:data` não foram compilados.** Todo o código Android (serviço, painel, tela, Room, DataStore)
  foi escrito sem acesso a compilador, SDK, KSP ou lint, e **nunca foi executado em um aparelho**. O primeiro CI deve
  apontar ajustes. Este item é o principal risco do projeto hoje. Sobre o `:data`: Foi escrito conforme a documentação consultada, mas
  nunca passou por um compilador, pelo KSP nem pelo lint. O primeiro CI pode apontar ajustes, principalmente na
  integração AGP 9 + KSP + plugin do Room. Não há testes instrumentados do banco ainda.
- **Versões pesquisadas em dezembro/2026** (Kotlin 2.4.21, AGP 9.5.3, Gradle 9.8.2, KSP 2.3.10, Room 2.8.5,
  DataStore 1.2.0, coroutines 1.10.2). Não adotei o Kotlin 2.5.0 (lançado em 02/12/2026) por ser muito recente,
  nem o Room 3 (artefato novo, não verificado). O DataStore e as coroutines podem ter versões mais novas.
- **Actions do GitHub** usam as versões `v4`; se o GitHub avisar de descontinuação, basta subir a versão.
- **Pesquisa técnica (item 22 do prompt) parcial:** na Fase 2 foram consultadas apenas as versões de
  Kotlin, AGP, Gradle, KSP e AndroidX. Documentação da Meta/Threads, políticas do Google Play, serviços de
  acessibilidade e problemas do HyperOS **ainda não foram consultados** e serão antes da Fase 3.
  Nenhuma API da plataforma foi presumida.
- **O Session Manager ainda não está ligado a nada real:** sem o serviço de acessibilidade (Fase 3), ninguém
  envia publicações observadas a ele. Hoje ele só é exercitado pelos testes.
- **Backup automático do Android:** o histórico fica em banco local; o `AndroidManifest` do app (Fase 3)
  precisará desativar o backup em nuvem desses dados.
- **Detecção de idioma** é heurística (palavras funcionais PT/EN/ES) e só filtra quando há evidência suficiente.
- **Relevância e feedback** são regras locais simples, sem modelo de aprendizado de máquina.
- **Termos da plataforma:** o uso do aplicativo em contas reais está sujeito aos termos do Threads/Meta.
  Os limites do Guardian reduzem o uso excessivo, mas não garantem ausência de restrições.
- **Distribuição:** serviços de acessibilidade usados para automação costumam ser restritos pelo Google Play.
  O APK é pensado para instalação manual; isso será detalhado na Fase 3.

## Fase 3

- **Risco de conta (o mais importante):** os Termos da Meta proíbem meios automatizados de acesso. A Threads API não
  oferece feed nem curtida, então só há a via da tela. O uso em conta real pode levar a restrição ou suspensão, e
  os limites do Guardian não garantem proteção. Por padrão o app só orienta; toque e rolagem pelo app são opcionais.
- **Google Play:** o app não é elegível. Distribuição apenas por instalação manual.
- **Os rótulos dos botões são hipóteses.** A estrutura interna do Threads não é documentada. "Curtir/Like" e
  "Descurtir/Curtido/Unlike/Liked" podem não corresponder ao que o aplicativo realmente expõe, e a heurística de
  contêiner da publicação pode agrupar elementos errados. É necessário calibrar no aparelho com o botão
  "Diagnóstico da tela". Até lá, o reconhecimento pode marcar tudo como incerto (o que é seguro, mas inútil).
- **Detecção de restrição só nos textos fora das publicações.** Se o aviso aparecer dentro da mesma área de uma
  publicação, pode não ser visto. Posts de terceiros falando em "conta suspensa" não disparam alerta (de propósito).
- **Sair do Threads:** a detecção usa a janela ativa e o desligamento de tela. Como os eventos do serviço são
  limitados ao pacote do Threads, a troca para outro app pode demorar até ~1,5 s para ser percebida.
- **HyperOS:** os relatos sobre o serviço ser desligado vêm de fabricantes de apps e usuários, não da Xiaomi. O app
  não tenta se manter vivo contra a vontade do sistema ou do usuário.
- **Não implementados ainda (Fase 4):** visão computacional (OpenCV/ML Kit), destaque visual do botão, modo
  laboratório com feed simulado, interface com 7 abas, gráficos, aprendizado do feedback persistido, assinatura de
  lançamento e testes instrumentados.
- **O APK de depuração** é assinado com a chave de depuração padrão e serve apenas para instalação manual.
