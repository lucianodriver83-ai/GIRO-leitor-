# O que estava quebrado e o que foi corrigido — Giro Leitor 3.4

## O problema, em palavras simples

O leitor **lia** a oferta da Uber, mas **lia errado**.

Na oferta exclusiva da Uber, a primeira linha do cartão é um resumo com o
total da corrida:

> **31 min • 12.5 km** • Est. de R$2,40/km

Só depois vêm os dois trechos de verdade:

> **4 min • 1.1 km** (até o passageiro)
> **27 minutos • 11.4 km** (a viagem)

O leitor pegava a primeira linha e achava que era o embarque. Então ele
calculava tudo errado. Na oferta do print do Luciano (UberX, R$ 30,06):

| | Antes (errado) | Depois (certo) |
|---|---|---|
| Embarque | 12,5 km / 31 min | 1,1 km / 4 min |
| Viagem | 1,1 km / 4 min | 11,4 km / 27 min |
| Total | 13,6 km / 35 min | 12,5 km / 31 min |
| R$/km | R$ 2,21 | R$ 2,40 |
| R$/hora | R$ 51,53 | R$ 58,18 |
| Veredito | MAIS OU MENOS | BOA |

O valor (R$ 30,06), os endereços, a nota do passageiro (4,86) e o
"Est. de R$2,40/km" já estavam certos antes. O erro era só na hora de
separar embarque e viagem. O "+R$ 2,50 incluído" também já estava certo:
ele já está dentro dos R$ 30,06, então não pode somar de novo.

## O que foi mudado no código

Só 2 arquivos, nada de nome de pacote, versão ou aparência:

1. **`app/src/main/java/com/example/domain/RideOfferParser.kt`**
   - Agora, quando aparecem 3 ou mais valores de km e de minutos, o leitor
     confere se o primeiro valor é a soma dos dois seguintes. Se for, ele
     entende que é a linha-resumo do total e tira ela da conta, deixando
     embarque e viagem na ordem certa. Com 2 valores (ofertas sem resumo),
     nada muda.
   - Funções novas: `dropSummaryPair` (uma para km, uma para minutos).

2. **`app/src/test/java/com/example/RideOfferParserTest.kt`**
   - 2 testes novos com a oferta exata do print (uma com ponto "12.5 km"
     e outra com vírgula "12,5 km"), conferindo todos os números.

Testado aqui: os 22 testes passam (20 antigos + 2 novos). O leitor agora
lê ponto e vírgula nos km, e o "R$2,40/km" com ou sem espaço depois do R$.

## O que NÃO foi mudado

- A leitura por acessibilidade já era o caminho principal e continua sendo.
  A captura de tela (OCR) continua só como alternativa, não precisa ligar
  ela para o leitor funcionar.
- Nada de serviço pago, propaganda, ou envio de dados para a internet.
- O APK **não** foi gerado aqui: este computador não consegue compilar o
  aplicativo inteiro (falta baixar as bibliotecas do Google e o Gradle não
  funciona aqui). O arquivo de compilação automática do GitHub
  (`.github/workflows/build-apk.yml`) já está pronto no projeto: é só subir
  o código no GitHub que ele gera o APK novo sozinho na aba Releases.

## O que o Luciano precisa conferir no celular

Se mesmo depois da correção não aparecer nada na hora da oferta, confere
nesta ordem:

1. **Acessibilidade ligada?** Configurações → Acessibilidade →
   Apps instalados → **Giro Leitor Automático** tem que estar ativado.
   No Moto G35 (Android 14), se a chave estiver cinza/bloqueada: vai em
   Informações do app → 3 pontinhos (⋮) → **Permitir configurações
   restritas**, depois volta e ativa.
2. **"Sobrepor a outros apps" ligado?** Sem essa permissão a bolhinha do
   leitor não aparece na tela (só chega a notificação). É em
   Configurações → Apps → Giro Leitor → Sobrepor a outros apps.
3. **Turno pausado?** Dentro do app, o turno não pode estar pausado, senão
   o leitor não lê nada.
4. **Se aparecer a bolhinha com número errado**, abre o diagnóstico dentro
   do app (ele guarda o texto cru que foi lido) e manda o print — assim dá
   para ver exatamente o que o leitor enxergou na tela.

---

## Segunda rodada (06/12/2026, à tarde): as 6 fotos novas

O Luciano mandou mais 6 prints — 2 do inDrive, 2 da 99 e 1 da Uber — e
eles mostraram um erro pior que o primeiro.

### O erro mais perigoso: a bolha dizia "ÓTIMA" de 1 trecho só

No inDrive, os rótulos com os trechos ficam desenhados no mapa (6 min /
1,9 km e 38 min / 12,4 km) e **não chegam** na leitura por
acessibilidade: só o cartão chega. O leitor só via "1,9 km • 3 min" — e
mesmo avisando "Dados incompletos", ele calculava R$/km, R$/h e dava
veredito com esse trecho só. Na oferta de R$ 27,00, a bolha mostrou
**R$ 14,21/km, R$ 540,00/h e "ÓTIMA"** — um número que podia fazer o
Luciano aceitar uma corrida ruim achando que era ótima. A conta certa
(com os 2 trechos) é R$ 1,89/km e R$ 36,82/h: **não compensa**.

### O que mudou agora

1. **Trecho só não vale mais.** Quando o leitor só enxerga 1 trecho
   (embarque ou viagem), ele mostra o valor da oferta e escreve
   "Dados incompletos — aguardando o outro trecho", mas **não mostra
   R$/km, nem R$/h, nem selo de veredito** (aparece "—" no lugar). Isso
   vale para a bolha, a notificação, o histórico, o resumo e a exportação
   para o GIRO — o "R$ 540,00/h ÓTIMA" não pode mais acontecer. O mesmo
   vale quando ele recalcula depois.
2. **Com os 2 trechos, o inDrive agora acerta qual é qual.** Os rótulos
   do mapa vêm na ordem de leitura (viagem antes do embarque), então o
   leitor trocava os trechos. Agora ele usa o "~1,9 km" do cartão (a
   distância até o passageiro) para dizer qual par é o embarque e qual é
   a viagem. O "3 min." do passageiro continua sendo ignorado (não é
   trecho nenhum).
3. **Cartão da 99 com números que não batem: sem chute.** No cartão de
   "Corrida longa" da 99 (R$ 54,89, "R$ 2,20 por km", x2,0 e "R$ 15,50
   incluídos"), os trechos somam 8,8 km, mas R$ 54,89 ÷ R$ 2,20 daria
   ~25 km. Investigando: a taxa de R$ 2,20 é o valor **base**, antes do
   multiplicador (x2,0) e do valor incluído — por isso valor ÷ taxa não
   bate com os trechos. Como não dá para saber qual número está certo, o
   leitor marca a leitura como incompleta (sem taxas e sem veredito) em
   vez de mostrar o "ÓTIMA" de R$ 6,24/km que mostrava antes. Ele nunca
   inventa uma distância total.
4. **Endereços da 99 corrigidos.** O "x2,0" estava sendo lido como
   endereço (por causa da vírgula) e o selo "Área de risco" também
   entrava no lugar do destino. Agora os dois são ignorados: origem é o
   Shopping Penha e destino é a Estação Prefeito Saladino, como no
   cartão.
5. **Estatísticas protegidas.** Leituras incompletas (com R$/km e R$/h
   zerados) não entram mais nas médias de "melhores horários", na
   comparação entre aplicativos, nas regiões nem na escolha de "melhor
   oferta" — senão puxavam as médias para baixo sem motivo.

### O veredito certo de cada oferta das fotos

Com as referências do Luciano (mínimo R$ 2,00/km e R$ 57/h):

| Oferta | Antes (errado) | Depois (certo) |
|---|---|---|
| inDrive R$ 27,00 (só 1 trecho na tela) | R$ 14,21/km, R$ 540,00/h, "ÓTIMA" | Sem R$/km e sem R$/h — "aguardando o outro trecho" |
| inDrive R$ 27,00 (2 trechos: 14,3 km / 44 min) | Trechos trocados (12,4 km de embarque) | R$ 1,89/km, R$ 36,82/h — **não compensa** |
| inDrive R$ 88,00 (56,6 km / 73 min) | Já estava certo | R$ 1,55/km, R$ 72,33/h — R$/h ok, R$/km abaixo da mínima; viagem longa, cuidado com a volta vazia |
| 99 R$ 54,89 "Corrida longa" (8,8 km / 37 min) | R$ 6,24/km, R$ 89,01/h, "ÓTIMA" | Sem R$/km e sem R$/h — números do cartão não batem entre si |
| UberX R$ 13,13 (8,6 km / 17 min) | Já estava certo | R$ 1,53/km, R$ 46,34/h — **não compensa** |

### Arquivos mudados nesta rodada

- `RideOfferParser.kt` (leitor, exportação e diagnóstico),
  `RideAnalytics.kt` (médias e "melhor oferta"),
  `OverlayHudManager.kt` (bolha), `RideNotificationHelper.kt`
  (notificação), `HistoryScreen.kt` e `TelemetryComponents.kt` (telas) —
  todos só para esconder taxa e selo quando os dados estão incompletos.
- `RideOfferParserTest.kt`: 6 testes novos, um para cada foto, com os
  números exatos dos prints. Testado aqui: **28 testes passam (22
  antigos + 6 novos), 0 falham**.
- O APK continua sem poder ser gerado aqui (mesmo motivo da rodada
  anterior): subir o código no GitHub que o Actions gera o APK novo.

---

## Rodada 3 — Exemplos das redes sociais (06/12/2026)

O Luciano disse que nas redes sociais tem print de oferta de monte.
Foram buscados prints reais de ofertas em Instagram, Facebook e na web
(busca de imagens) e 7 exemplos legíveis foram testados no leitor, um por
um, com a conta feita na mão para conferir. As imagens estão em
`test-offer-screenshots/` (só o cartão da oferta; sem rosto legível nem
endereço completo no relatório).

### O que foi testado e o resultado

| Exemplo | Conta certa (na mão) | O que o leitor fez |
|---|---|---|
| UberX Exclusivo R$ 27,65 (55content, ponto decimal) | 6,2 km / 25 min, R$ 4,46/km, R$ 66,36/h — ÓTIMA | Leu tudo certo, ÓTIMA |
| UberX R$ 19,61 (Pegga, Porto Alegre, ponto decimal) | 16,3 km / 34 min, R$ 1,20/km, R$ 34,61/h — RUIM | Leu tudo certo, RUIM |
| UberX Exclusivo R$ 7,00 (Pegga, vírgula decimal) | 2,2 km / 7 min, R$ 3,18/km, R$ 60,00/h — seria BOA, mas nota 4,63 rebaixa | Leu tudo certo, MAIS OU MENOS |
| 99 "Corrida longa" R$ 54,89 (mockup oficial da 99) | Trechos 8,8 km, mas a taxa "R$2,20 por km" é a base antes do x2,0 — os números não batem | Marcou incompleto, sem taxas e sem veredito (não mostra número que pode estar errado) |
| 99 R$ 7,66 (Diadema, embarque em metros "662m") | 3,762 km / 17 min, R$ 2,04/km, R$ 27,04/h — MAIS OU MENOS | Leu tudo certo, incluindo os 662 m |
| 99Pop R$ 7,50 (São Gonçalo, "áreas perigosas") | 4,4 km / 15 min, R$ 1,70/km, R$ 30,00/h — MAIS OU MENOS | Leu tudo certo, ignorou o aviso de área perigosa |
| Mob Simples R$ 37,35 (app de BH, fora do escopo) | 13,2 km, sem nenhum tempo na tela — não dá para calcular R$/h | Marcou incompleto, sem taxas e sem veredito |

### O que foi corrigido nesta rodada

**Nada no leitor.** Os 7 exemplos já passavam com o código atual — as
duas correções das rodadas anteriores (linha-resumo da Uber e dados
incompletos sem taxas nem veredito) cobrem todos esses formatos: ponto
e vírgula, metros, taxa declarada no cartão, nota baixa do passageiro.

Duas limitações conhecidas, sem correção (não valem o risco de mexer):
- O cartão "Corrida longa" da 99 mostra uma taxa base que não bate com
  os trechos; o leitor prefere não mostrar número do que mostrar um
  número que pode estar errado.
- O Mob Simples não é Uber/99/inDrive, então o leitor não reconhece o
  app; os trechos até vêm trocados (a viagem aparece antes do embarque
  no texto), mas o total em km está certo.

### Arquivos mudados nesta rodada

- `RideOfferParserTest.kt`: 7 testes novos com os números exatos desses
  exemplos. Testado aqui: **35 testes passam (28 antigos + 7 novos),
  0 falham**.
- `test-offer-screenshots/`: 8 arquivos (7 imagens + o GIF original do
  cartão novo da 99) e `SOURCES.md` com a origem de cada um.
- O APK continua sem poder ser gerado aqui (Gradle não funciona neste
  computador e o projeto precisa de bibliotecas que não dá para baixar
  offline): subir o código no GitHub que o Actions gera o APK novo.

### Não encontrado nas redes

- Nenhum print legível de oferta **Radar** da Uber foi encontrado (só
  foto de celular no painel e o radar de outro app, o Motorista ON).
  O Radar usa o mesmo cartão da oferta exclusiva, então os testes de
  exclusivo já cobrem o formato.
- O post do grupo de Facebook com o pacote "UberX (2)" de R$ 14,30 (Novo
  Hamburgo) não pôde ser baixado — o Facebook bloqueou o download da
  foto. O formato de pacote com 2 corridas continua sem um teste real.

---

## Rodada 4 — Conclusão automática da corrida (06/12/2026)

### A ideia, em palavras simples

Antes, só você marcava a corrida como concluída, na mão. Agora o Leitor
também percebe sozinho quando a corrida terminou — olhando para a tela de
avaliação do passageiro, aquela que aparece no fim de cada viagem.

Funciona assim:

1. Você aceita a corrida na Uber, na 99 ou no inDrive (e toca em "Aceita"
   na bolhinha do Leitor, como já fazia).
2. Quando a viagem termina e aparece a tela para avaliar o passageiro
   (as estrelinhas), o Leitor marca aquela corrida como concluída sozinho.
3. Se aparecer o resumo com "Você ganhou R$ X", ele ainda pega o valor
   final de verdade — que pode ser um pouco diferente do valor da oferta.
4. Se a viagem for cancelada ("Viagem cancelada", "O passageiro
   cancelou"), ele marca a corrida como recusada, nunca como concluída.
5. Chega uma notificação no celular avisando o que ele marcou sozinho.

### O que ele observa na tela

- **Tela de avaliação (Uber, 99 e inDrive):** "Como foi a viagem com
  [nome]?", "Avalie o passageiro", "Avaliar corrida", com as estrelas de
  1 a 5 e o botão "Enviar avaliação".
- **Tela de resumo da corrida (Uber e 99):** "Detalhes da corrida" com
  "Você ganhou R$ X" no topo e "Seus ganhos" / "Pago pelo passageiro".
  O valor final só vale quando fica entre 40% e 130% do valor da oferta
  (o líquido costuma ser um pouco menor que a oferta). Fora disso, ele
  mantém o valor da oferta e deixa marcado para você confirmar.
- **Tela de cancelamento:** "Viagem cancelada", "Corrida cancelada",
  "O passageiro cancelou a viagem".

### O que continua na sua mão

- **A oferta sozinha nunca conclui nada.** Só ver a oferta não prova que
  a corrida aconteceu.
- **Você pode corrigir tudo.** Se ele marcar errado, é só mudar o status
  na mão no app — a sua escolha sempre vence a automática.
- **Sem valor final na tela, a receita não é confirmada.** Na tela de
  avaliação não aparece valor: aí ele marca como concluída com o valor
  da oferta, mas deixa marcado "valor final não confirmado" e a receita
  só entra no Nexus depois que você confirmar o valor na mão (é só
  marcar a corrida como concluída manualmente que confirma).
- **Para funcionar, precisa tocar em "Aceita" na bolhinha** quando você
  aceita a corrida no app da Uber/99/inDrive. Se a corrida ficar só como
  "vista" no Leitor, ele não conclui sozinho — é de propósito, para não
  concluir uma oferta que você nem aceitou.

### Textos exatos usados (para conferir no aparelho de verdade)

- Uber: "Como foi a viagem com [nome]?", "Avalie [nome]", "Enviar
  avaliação", "Detalhes da corrida", "Você ganhou R$ X", "Seus ganhos".
- 99: "Avalie o passageiro", "Como foi a viagem?", "Você ganhou R$ X",
  "Detalhes da corrida", "Seus ganhos", "Pago pelo passageiro".
- inDrive: "Avaliar corrida", "Como foi a viagem?", estrelas, "Enviar".
- Cancelamento (todos): "Viagem cancelada", "Corrida cancelada",
  "O passageiro cancelou a viagem", "O passageiro cancelou".

### Testes desta rodada

18 testes novos, todos com os textos reais das telas acima: avaliação da
Uber/99/inDrive, resumo com valor final, cancelamento, oferta sozinha
(nunca conclui), tela de navegação (não é fim de viagem), lista de ganhos
(abrir um resumo antigo não conclui a corrida atual), sem corrida aceita
(não faz nada), corrida aceita há mais de 8 horas (não marca), corrida de
outro app (não marca), valor final dentro e fora da faixa, e a trava da
exportação (receita só confirmada com valor final confirmado).

**Resultado: 59 testes passam (41 antigos + 18 novos), 0 falham.**

### Arquivos mudados nesta rodada

- Novo: `app/src/main/java/com/example/domain/TripEndDetector.kt` — o
  detector puro (sem Android): reconhece as telas, acha a corrida aceita
  correspondente e decide o valor final.
- `RideReaderAccessibilityService.kt`: chama o detector antes do parser
  de ofertas; a tela de fim de viagem nunca vira oferta.
- `RideRepository.kt`: concluir/recusar automaticamente (só se ainda
  estiver ACEITA); mudança manual limpa os marcadores de automático.
- `RideModels.kt` / `RideScanEntity.kt` / `RideScanDatabase.kt` (versão
  7, migração 6→7) / `RideScanDao.kt`: dois campos novos,
  `completedAutomatically` e `finalFareUnconfirmed`.
- `RideOfferParser.kt` (só a exportação, não a leitura de ofertas):
  `receitaConfirmada` só é verdadeira com valor final confirmado; dois
  campos novos no JSON (`concluidaAutomaticamente`,
  `valorFinalNaoConfirmado`) e aviso no resumo compartilhado.
- `RideNotificationHelper.kt`: notificação de "concluída
  automaticamente" / "corrida cancelada".
- Novo: `app/src/test/java/com/example/TripEndDetectorTest.kt` (18 testes).

### O que ainda falta testar no aparelho de verdade

- **Nunca testado num aparelho real:** não dá para confirmar aqui que a
  árvore de acessibilidade do app Uber Driver / 99 entrega o texto da
  tela de avaliação e do resumo (os textos usados são os documentados
  pela Uber/99 e os que aparecem nos prints de motoristas, mas a Uber e
  a 99 podem mudar o texto ou o layout — se mudarem, o detector
  simplesmente não dispara, nunca inventa uma conclusão).
- **O APK não foi gerado aqui** (Gradle não funciona neste computador):
  subir o código no GitHub que o Actions gera o APK novo.
- As partes com Android/Room/Compose (serviço, repositório, banco,
  notificação) foram revisadas por leitura, mas **não compiladas aqui** —
  o primeiro build do Actions é a prova real delas. O detector, os
  modelos e a exportação **foram** compilados e testados (na Rodada 4
  eram 59/59; na Rodada 5 são 70/70).
- Para testar no celular: aceite uma corrida tocando em "Aceita" na
  bolhinha, termine a viagem, e veja se chega a notificação de conclusão
  automática. Depois confira no histórico se a corrida está como
  concluída e com o valor certo. Se a tela de avaliação da Uber/99 no
  seu celular tiver um texto diferente, manda um print que eu ajusto o
  detector.

## Rodada 5 — Tela dividida, leitura velha repetida e fim do compartilhamento de tela (06/12/2026, à tarde)

### O que o Luciano viu no tablet
- A bolha aparece, mas não lia as ofertas da Uber na tela dividida (mapa
  à esquerda, oferta à direita). Ela ficava presa numa leitura velha de
  inDrive (R$ 10,18) — e ele nem tinha ligado o inDrive.
- Ele tocava no card para dispensar e o card voltava; a notificação
  aparecia toda hora e descia a barra de notificações.
- Ele pediu três coisas: (1) esperar um tempo antes de mandar de novo,
  mas não muito, porque o card da corrida passa rápido; (2) abandonar a
  transmissão de tela (compartilhamento/OCR) como leitura automática,
  porque pesa no tablet de 4 GB; (3) a leitura automática ser só por
  acessibilidade, lendo em tela dividida e sem repetir leitura velha.

### O que estava causando isso (4 causas, não uma só)
1. **A pílula de ganhos virava a tarifa.** Na tela dividida, a janela da
   Uber traz a pílula "R$ 86,88" (ganhos do dia) antes da tarifa de
   verdade. O leitor pegava o primeiro valor em R$ da tela — R$ 86,88 —
   e marcava a leitura como incompleta. A assinatura errada ainda
   bloqueava as próximas ofertas.
2. **O serviço só lia quando o sistema avisava.** Em tela dividida, a
   janela em segundo plano nem sempre gera aviso de mudança de conteúdo
   — sem aviso, não havia leitura nenhuma.
3. **A leitura velha voltava sozinha.** O caminho de captura, ao não
   receber frame novo, reprocessava os painéis guardados da última
   leitura e mostrava de novo como se fosse atual (é de onde vinha o
   inDrive R$ 10,18). E cada mudança da tela da Uber republicava a
   mesma oferta: não havia espera entre um aviso e outro, e cada oferta
   nova criava uma notificação nova em vez de atualizar a que já estava
   lá.
4. **O card tapava o valor da oferta.** No tablet em paisagem, o card
   começava no meio da tela, por cima do valor da oferta da Uber.

### O que foi corrigido
- **Tarifa certa na tela dividida** (`RideOfferParser.kt`): quando a
  tarifa escolhida não bate com taxa declarada × trechos, mas outro valor
  na tela bate quase exato (R$ 25,07 ÷ R$ 2,43 = 10,3 km), o leitor usa
  o valor certo. A tarifa "Aceitar por R$ X" nunca é trocada. O selo
  "Adolescente" não vira mais destino, e "1,2x" e "4,94 · 367 corridas"
  não viram mais endereço. O botão "Tenho interesse" do Radar agora
  conta como oferta.
- **Revarredura a cada 2 segundos** (`RideReaderAccessibilityService.kt`):
  mesmo sem aviso do sistema, o serviço re-escaneia as janelas visíveis
  a cada 2 s quando há app de corrida na tela e o turno não está pausado.
  Só extrai texto quando há janela de corrida visível, para não gastar
  bateria à toa.
- **Espera entre avisos — anti-repetição** (novo `OfferCooldown.kt`):
  oferta realmente nova (valor ou km diferentes) aparece na hora; a
  mesma oferta só volta depois de **2 minutos**; e mesmo sendo oferta
  diferente, não aparece outro card da mesma plataforma antes de
  **5 segundos** do anterior (segura o "pisca" do card quando o texto
  varia entre leituras). Os minutos não definem a oferta — eles variam
  sozinhos na tela. Isso segue o padrão do "Notification Cooldown" do
  Android 15/16 e da recomendação para desenvolvedores: avisar só na
  mudança de conteúdo e atualizar a mesma notificação em vez de criar
  outra. O toque no card continua dispensando aquela oferta (a dispensa
  também dura 2 minutos).
- **Uma notificação por plataforma** (`RideNotificationHelper.kt`): a
  oferta nova atualiza a notificação da plataforma em vez de criar
  outra. Quando o card some (toque, sozinho ou fim da viagem), a
  notificação some junto. Quando a viagem termina (tela de avaliação,
  resumo ou cancelamento), o card e a notificação da plataforma somem
  na hora, sem esperar os 25 s.
- **Card não tapa mais a oferta** (`OverlayHudManager.kt`): no tablet em
  paisagem, o card novo começa à esquerda, sobre o mapa.
- **Compartilhamento de tela removido** (Rodada 5): o serviço de captura
  (`ScreenCaptureService.kt`) foi apagado — junto com a varredura a cada
  750 ms, o OCR automático e a notificação de "Compartilhamento ativo".
  A leitura automática agora é **só por acessibilidade**. O que ficou:
  a leitura de print/foto manual na tela do app (o motorista escolhe a
  foto e o Leitor lê uma vez só). O botão "Compartilhar Tela ao Vivo
  (OCR)" sumiu da tela do app. A permissão de captura saiu do manifesto.
- **Testes novos:** 5 testes com os textos exatos das 4 fotos (Negocia
  R$ 27,66; Radar R$ 11,08, R$ 25,07 e R$ 41,01; e a janela inteira do
  tablet com a pílula R$ 86,88) e 6 testes do anti-repetição. **Suíte:
  70 passaram, 0 falharam, de 70.**

### O que o Luciano precisa conferir no celular (depois do novo APK)
- Ativar a acessibilidade do Giro Leitor (se a chave estiver cinza no
  Moto G35: Info do App → 3 pontinhos → Permitir configurações
  restritas). A bolha e a leitura agora dependem só disso — não precisa
  mais ligar o compartilhamento de tela, e ele nem aparece mais.
- Abrir a Uber no tablet em paisagem e esperar uma oferta: o card tem
  que mostrar o valor certo da oferta (não R$ 86,88) e ficar à esquerda,
  sem tapar o valor.
- Quando a oferta mudar, o card muda junto na hora. Quando tocar no
  card para dispensar, ele some e não volta por 2 minutos. A barra de
  notificações fica com no máximo uma notificação por aplicativo (Uber,
  99, inDrive) e ela some junto com o card.
- Pausar o turno ("Modo Economia") continua parando a leitura de
  verdade — o serviço não escaneia com o turno pausado.

### O que ainda falta testar no aparelho de verdade
- **Nunca testado num aparelho real:** o primeiro build do Actions é a
  prova real das partes com Android (serviço, overlay, notificação) —
  elas foram revisadas por leitura, mas **não compiladas aqui** (Gradle
  não funciona neste computador). O parser, o anti-repetição e a
  exportação **foram** compilados e testados (70/70).
- Se a Uber mudar o texto ou o layout das telas, o leitor pode parar de
  ler — nesse caso manda um print que eu ajusto.
