# Pesquisa técnica (dezembro/2026)

Consultas feitas na web na Fase 3, com as conclusões que mudaram o projeto. Nada aqui foi presumido: o que
não pôde ser verificado está marcado.

## 1. Meta / Threads

- A **Threads API** oficial (documentação atualizada em jul/2026) cobre publicação, recuperação de mídia e
  perfis, gerenciamento de respostas, insights, busca por palavra-chave e webhooks. **Não há endpoint para ler o
  feed inicial nem para curtir publicações.**
- Os **Termos de Serviço da Meta** proíbem acessar ou coletar dados dos serviços "por meios automatizados" sem
  permissão prévia. A Meta já moveu ações judiciais contra softwares de automação de curtidas/comentários e
  trata o uso de automação como violação dos termos.
- **Consequência:** a única forma de operar o Threads por aplicativo é pela tela (acessibilidade), o que fica numa
  zona que os termos desaconselham. O risco real é de **restrição ou suspensão da conta**. Os limites do
  Account Guardian reduzem o uso excessivo, mas não eliminam esse risco.
- **Resposta do projeto:** por padrão o aplicativo só **orienta** (o usuário toca no coração e rola a tela). O
  toque e a rolagem pelo aplicativo são opcionais e vêm **desligados**. O aviso de uso informa o risco e exige
  consentimento. Não há camuflagem: gestos são determinísticos e uniformes.

## 2. Google Play

- A política da API de Acessibilidade proíbe qualquer uso que permita ao app iniciar, planejar e executar
  ações de forma autônoma; só ferramentas de acessibilidade verificadas (`isAccessibilityTool`) têm exceção, e
  esse não é o caso do ThreadSmart. Apps comuns precisam de divulgação destacada com consentimento afirmativo e
  de uma declaração no Play Console.
- **Consequência:** o ThreadSmart **não deve ser publicado na Google Play**. A distribuição é por instalação
  manual do APK. O serviço **não** declara `isAccessibilityTool`.

## 3. Android 13+ e HyperOS

- **Configurações restritas** (Android 13+, reforçadas no Android 15): apps instalados fora da Play Store
  não conseguem ativar o serviço de acessibilidade até o usuário escolher "Permitir configurações restritas"
  nas informações do app (no HyperOS, menu ⋮).
- **HyperOS** (relatos de fabricantes de apps e de usuários, não documentação oficial da Xiaomi): encerra ou
  congela serviços de acessibilidade em segundo plano; a chave do serviço pode continuar "ligada" nos ajustes
  enquanto o serviço está inativo; algumas atualizações desligam o serviço silenciosamente. Mitigações
  recomendadas: início automático ligado, bateria "Sem restrições" e app travado na tela de recentes.
- O aplicativo **não tenta impedir que o sistema o encerre**; apenas orienta o usuário sobre os ajustes.

## 4. Pacote do Threads

- O pacote Android do Threads é `com.instagram.barcelona` (conferido em listagens de APK). A estrutura
  interna das telas **não é documentada**; os rótulos dos botões usados pelo reconhecimento são hipóteses
  (veja `docs/LIMITACOES.md`) e devem ser calibrados com o botão "Diagnóstico da tela".

## 5. Versões

Veja `gradle/libs.versions.toml` e `docs/LIMITACOES.md`.
