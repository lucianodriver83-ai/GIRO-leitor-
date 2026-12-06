# Integração offline: Giro Leitor → GIRO PRO NEXUS

Verificação feita em 06/12/2026. Objetivo: o Leitor captura as ofertas e
corridas, exporta um arquivo JSON com um toque, o Nexus importa o arquivo,
soma só o que foi concluído, e nunca duplica o que já foi importado.
Sem Firebase, sem servidor, sem internet na transferência.

## Resumo curto

- **O arquivo do Leitor já existe e já tem quase tudo que o Nexus precisa.**
  O que faltava era: o dia do turno em cada corrida, o valor em centavos
  (inteiro) e a hora da leitura. Isso foi acrescentado no Leitor.
- **O Nexus ainda NÃO aceita o arquivo do Leitor.** Hoje ele só importa
  backup dele mesmo (`importbackup` / `restorebackup`). Falta criar a ação
  `importleitor` no Nexus — a proposta exata está na seção 5, **ainda não
  aplicada**: o Luciano precisa ver e aprovar antes.
- **Oferta, aceita e concluída não se misturam** se a importação seguir a
  regra proposta: só entra no faturamento o que está `CONCLUIDA` com
  `receitaConfirmada` verdadeira. Oferta vista, aceita-não-concluída e
  recusada entram só como estatística (taxa de aceitação), nunca como receita.
- **Duplicata:** o arquivo traz um `idUnico` por corrida. A importação
  proposta guarda os IDs já importados e ignora quem repetir. Além disso,
  foi colocada uma guarda no Leitor para a mesma oferta não ser gravada
  duas vezes quando o leitor dispara várias vezes na mesma tela.

## 1. O que o Leitor exporta (arquivo JSON)

Função: `RideShareFormatter.toFinancialExportJson` (em
`app/src/main/java/com/example/domain/RideOfferParser.kt`, linhas 977–1027),
agora enriquecida por `LeitorNexusExport.toNexusBundleJson` (arquivo novo:
`app/src/main/java/com/example/domain/LeitorNexusExport.kt`).

Envelope do arquivo:

| Campo | Valor / exemplo |
|---|---|
| `origemApp` | `"GiroLeitor"` |
| `versao` | `2` (continua 2; os campos novos são acréscimo, não mudam o formato) |
| `formato` | `"giro-leitor-corridas"` |
| `exportadoEm` | `"2026-12-06T13:00:00-03:00"` (data/hora com fuso) |
| `periodo` | `"Hoje"`, `"7 dias"`, `"30 dias"` ou `"Tudo"` |
| `corridas` | lista de corridas (ver abaixo) |
| `custosConfigurados` | custo/km configurado no Leitor (só referência) |
| `gastos` | despesas lançadas no Leitor |

Cada corrida em `corridas`:

| Campo | Exemplo | Observação |
|---|---|---|
| `idUnico` | `"gl1-f468af1ecde2dacbd38a"` | Chave da deduplicação. É um resumo (SHA-256) de `plataforma + instante da leitura + valor + km`. Estável por leitura, não por corrida (ver seção 3, item 7). |
| `situacao` | `"VISUALIZADA"`, `"ACEITA"`, `"CONCLUIDA"` ou `"RECUSADA"` | O usuário marca Aceita/Concluída/Recusada na mão, no app. Não existe `EXPIRADA`. |
| `receitaConfirmada` | `true` / `false` | Só é `true` quando a corrida é `CONCLUIDA` e o valor é maior que zero. |
| `dataHora` | `"2026-12-05T15:00:00"` | Hora local, sem fuso. |
| `dataHoraIso` | `"2026-12-05T15:00:00-03:00"` | Hora local, com fuso. É este que a importação deve usar. |
| `diaTurno` | `"2026-12-05"` | **Novo.** Dia do turno da corrida. Corrida lida entre 00:00 e 03:59 cai no dia anterior (regra do Luciano: 99 vira à meia-noite, Uber às 4h). |
| `horaLocal` | `15` | **Novo.** Hora do dia (0–23) em que a oferta foi lida. Serve para a rentabilidade por horário. |
| `app` | `"Uber"`, `"99"`, `"inDrive"` (também `"iFood"`, `"Lalamove"`, `"Outro App"`) | Nome de exibição, diferente do Nexus (ver seção 3). |
| `valorBruto` | `30.06` | Reais, com vírgula decimal (número). |
| `valorBrutoCentavos` | `3006` | **Novo.** Valor bruto em centavos (inteiro), para não depender de arredondamento. |
| `kmTotal` | `12.5` | Km da corrida (embarque + viagem). |
| `minutosTotal` | `31` | Minutos (embarque + viagem). |
| `regiao` | `"Vila Arbame"` | Bairro tirado do endereço de origem (ou destino). **Rodada 6:** quando a corrida foi aceita pelo botão "Aceitei", a região do GPS no momento do toque tem prioridade (é onde ele realmente estava). |
| `latitude`, `longitude` | `-23.6`, `-46.67` | **Novo (Rodada 6).** Coordenadas do aceite pelo GPS, só quando o GPS entregou alguma. O Nexus ignora se não conhecer — são só para a região quando o nome não veio. |
| `origemEndereco`, `destinoEndereco` | endereços completos | |
| `kmDeslocamento`, `kmViagem` | `1.1`, `11.4` | Km do embarque e da viagem, separados. |
| `rsPorKm`, `rsPorHora`, `rsPorMinuto` | `2.4`, `58.18`, `0.97` | Calculados pelo Leitor com o custo dele. |
| `lucroLiquido`, `custoEstimado`, `liquidoPorKm` | `17.68`, `12.38`, `1.41` | Calculados com o custo configurado **no Leitor** (padrão antigo: R$ 0,65/km) — não usar como lucro oficial do Nexus. |
| `bonus` | `0` | Bônus incluído no valor. |
| `notaPassageiro` | `4.86` ou `null` | |
| `veredito` | `"ÓTIMA"`, `"BOA"`, `"MAIS OU MENOS"`, `"RUIM"` | Veredito do Leitor na hora da oferta. |
| `dadosIncompletos` | `true` / `false` | Verdadeiro quando o Leitor só capturou um trecho da oferta (ex.: só o embarque). O valor pode estar certo, mas km e minutos não são confiáveis. A importação importa o valor, mas marca a corrida como incompleta na tabela `leitorRides` (ver seção 5, regra 7). |
| `origem` | `"Leitor Automático"`, `"Print / Foto"`, `"Texto Colado"` | De onde a leitura veio. (Rodada 5: `"Compartilhar Tela"` não existe mais — a captura automática foi removida.) |
| `id` | `0`, `1`, `2`… | **Não usar.** É o número interno do banco do celular; muda se reinstalar o app. |
| `statusDecisao`, `aceita` | `"Concluída"`, `true` | Campos antigos, mantidos por compatibilidade. |

Pontos importantes do lado do Leitor:

- O arquivo exporta **todas** as corridas do período, de qualquer situação
  (vista, aceita, concluída, recusada). Quem filtra é a importação.
- O botão "Copiar Somente Aceitas" e o evento `giropronexus:accepted_rides`
  da tela de ponte (HtmlBridgeScreen) mandam aceitas **+** concluídas —
  aceita-não-concluída conta ali. Isso é do Leitor antigo; a importação por
  arquivo proposta aqui não usa esse caminho.
- Os eventos `giropronexus:bundle` / `giropronexus:accepted_rides` foram
  feitos para o app HTML antigo, aberto dentro do Leitor. O GIRO PRO NEXUS
  atual é um app da Muse e **não recebe esses eventos** — esse caminho de
  ponte está morto. A integração válida é o arquivo JSON.
- O `custosConfigurados` do Leitor usa valores antigos dele (ex.:
  combustível R$ 5,90/L, 10,5 km/L, custo R$ 0,65/km). Os valores certos
  do Luciano estão no Nexus (R$ 3,91/L, 6,80 km/L). **Nunca** importar
  esses custos por cima do carro do Nexus.

## 2. O que o Nexus aceita hoje

Ações lidas em 06/12/2026 no artefato `giro-pro-nexus` (nada foi alterado):

- `importbackup`: importa um backup do app GIRO antigo. Espera
  `{settings, car, shifts[], bills[], fuelLogs[], offDays[],
  generalExpenses[], historyAggregates[]}`. Os turnos são por dia:
  `{date: "2026-12-05", startAtMs, endAtMs, pausedMs, kmTotal,
  entries: [{app: "99"|"uber"|"indrive"|"other", amountCents, rides}],
  expenses: []}`. Valores em **centavos** (inteiro), km em km, tempos em
  milissegundos. É aditivo e idempotente (não apaga o que já existe).
- `restorebackup`: restaura um backup exportado pelo próprio Nexus
  (Ajustes → Backup). Mesmo formato de turnos, mais `reminders` e
  `pulseChecks`, e campos extras no turno (`mode`, `acceptancePct`,
  `cancellationPct`, `emptyKm`, `productiveMinutes`, `uberBlackCents`,
  `manualHoursMs`, `kmStart`, `kmEnd`).
- `saveshift`: cria ou atualiza um turno completo (mesmo formato de turno).
- **Não existe nenhuma ação que aceite o arquivo do Leitor.**
  Não existe tabela de corridas por oferta no Nexus, nem lista de
  `idUnico` já importados. Os turnos de hoje têm entradas por app e por
  dia, sem hora nem região por corrida.

Estado real conferido em 06/12/2026 (só leitura): 32 turnos, o turno de
05/12 com Uber R$ 276,31 (8 corridas) e 99 R$ 432,87 (12 corridas), e o
turno de 06/12 aberto e vazio. Nada foi importado nem alterado neste teste.

## 3. Diferenças encontradas (uma por uma)

1. **Formato não aceito.** O Nexus não conhece `formato:
   "giro-leitor-corridas"` nem `versao: 2` do Leitor. É preciso criar a
   ação `importleitor` (proposta na seção 5). Sem ela, o arquivo não entra.
2. **Granularidade.** O Leitor exporta corrida por corrida; o Nexus guarda
   turno por dia com entradas por app. Para importar, é preciso somar as
   concluídas por (dia + app). Hora e região por corrida se perdem nessa
   soma — por isso a proposta guarda também as corridas numa tabela nova
   (`leitorRides`), para a análise por horário/região/app existir de verdade.
3. **Unidade de dinheiro.** Leitor: reais com decimais (`valorBruto:
   30.06`). Nexus: centavos inteiros (`amountCents: 3006`). Novo campo
   `valorBrutoCentavos` resolve sem arredondamento.
4. **Nome do app.** Leitor: `"Uber"`, `"99"`, `"inDrive"`. Nexus:
   `"uber"`, `"99"`, `"indrive"` (e `"other"` para o resto, incluindo
   iFood e Lalamove). A importação traduz os nomes.
5. **Data e hora.** Leitor: `dataHoraIso` com fuso. Nexus: `date`
   (`"yyyy-MM-dd"`) + `startAtMs`/`endAtMs` em ms. Novo campo `diaTurno`
   já resolve o dia do turno no Leitor, com a regra da virada.
6. **Situação da corrida.** O Nexus não tem situação por corrida. Regra da
   importação proposta: **só `CONCLUIDA` + `receitaConfirmada` vira
   receita**. `ACEITA` (aceitou mas não confirmou que terminou) não entra;
   `VISUALIZADA` e `RECUSADA` também não. Se isso não for respeitado, uma
   oferta só vista infla o faturamento.
7. **Deduplicação fraca no `idUnico`.** O `idUnico` é feito a partir do
   instante da leitura + valor + km. Se a mesma oferta for lida duas vezes
   (o leitor dispara várias vezes com o cartão na tela), cada leitura gera
   um `idUnico` diferente — o Nexus não perceberia que é a mesma corrida.
   Corrigido no Leitor (ver seção 4, item 2): a releitura da mesma oferta
   em menos de 5 minutos não grava um registro novo.
8. **Campo `id` não é estável.** É o número interno do banco do celular;
   muda se o app for reinstalado. Nunca usar como chave. Usar `idUnico`.
9. **Horas trabalhadas.** O Leitor não sabe quantas horas o turno durou —
   só os minutos de cada corrida. Somar os minutos das corridas não é a
   hora do turno (falta o tempo parado e o deslocamento vazio). A
   importação proposta **não inventa horas**: deixa `manualHoursMs` vazio
   e anota no turno que as horas precisam de confirmação no fechamento.
10. **Km do dia.** Somar o `kmTotal` das concluídas dá o km das corridas,
    não o km total do dia (falta o km vazio). A proposta só preenche o
    `kmTotal` do turno quando ele está vazio, e anota isso nas observações.
11. **Sem situação "expirada".** O Leitor só tem vista/aceita/concluída/
    recusada. Oferta que expirou na tela fica como `VISUALIZADA` para
    sempre. Para a taxa de aceitação, vista e expirada ficam misturadas.
    Não foi mudado agora (precisaria detectar a expiração na tela); fica
    como melhoria futura.
12. **Custos diferentes.** O `custosConfigurados` e o `lucroLiquido` do
    Leitor usam o custo antigo dele (R$ 0,65/km). O Nexus usa os valores
    reais (R$ 3,91/L, 6,80 km/L, R$ 0,06/km de manutenção). A importação
    **não** toca no carro nem nas metas do Nexus; o lucro é recalculado
    pelo Nexus.
13. **"Aceitas" do Leitor inclui aceita-não-concluída.** O total
    `acceptedTotalFare` e o `todayAcceptedGross` do Leitor somam `ACEITA` +
    `CONCLUIDA`. No Leitor, "aceito" é dinheiro esperado, não confirmado.
    Não foi mudado (é o comportamento do painel dele); a importação do
    Nexus usa só `CONCLUIDA`, então o problema não atravessa para o Nexus.
14. **Ponte por eventos não funciona com o Nexus atual.** Os eventos
    `giropronexus:bundle` e `giropronexus:accepted_rides` só chegam ao app
    HTML antigo aberto dentro do Leitor. O Nexus da Muse não os recebe.
    A integração válida é o arquivo JSON. Nada a mudar no Leitor por isso
    (os eventos são inofensivos).
15. **Despesas (`gastos`).** O Leitor exporta `{id, dataHora, categoria,
    valor, observacao}`; o Nexus aceita despesas gerais
    `{date, description, category, amountCents}`. Dá para mapear, mas o
    `restorebackup` não tem despesas gerais — só despesas do turno. A
    proposta importa cada gasto como despesa do turno daquele dia, quando
    o turno existir; quando não existir, ela lista como "não importado"
    no resumo, em vez de inventar um turno.

## 4. O que foi corrigido no Leitor

Nada foi publicado no GitHub e nenhum APK foi gerado aqui. Arquivos
alterados em `~/workspace/giro-leitor-src/`:

1. **Novo: `app/src/main/java/com/example/domain/LeitorNexusExport.kt`**
   - `shiftDay(millis)`: dia do turno com a regra da virada (00:00–03:59
     = dia anterior).
   - `hourOfDay(millis)`: hora local da leitura.
   - `enrichRideJson(rideJson)`: acrescenta `diaTurno`,
     `valorBrutoCentavos` e `horaLocal` a cada corrida do JSON, sem tocar
     nos campos existentes.
   - `toNexusBundleJson(...)`: mesmo envelope do exportador atual, com
     as corridas enriquecidas. O `versao` continua `2` (campos novos são
     acréscimo; quem lê o arquivo antigo ignora o que não conhece).
2. **Alterado: `app/src/main/java/com/example/data/repository/RideRepository.kt`
   (função `recordRide`)** — guarda contra releitura: se já existe uma
   leitura da mesma plataforma, mesmo valor e mesmo km, com menos de 5
   minutos de diferença, a leitura nova é descartada e a antiga é
   devolvida. Assim a mesma oferta não vira dois registros com dois
   `idUnico` diferentes.
3. **Chamadas de exportação trocadas para o pacote enriquecido**
   (mesma função, só muda de onde sai o JSON):
   - `RotaLucroViewModel.saveExportBundleToUri` (salvar arquivo .json);
   - `HistoryScreen` (copiar e compartilhar o pacote, 2 lugares);
   - `HtmlBridgeScreen` (pacote enviado à ponte, 1 lugar).
   Em todos os casos foi só trocar `RideShareFormatter.toFinancialExportJson`
   por `LeitorNexusExport.toNexusBundleJson` e acrescentar o import.
4. **Novo teste: `app/src/test/java/com/example/LeitorNexusExportTest.kt`**
   (3 testes, ver seção 6).

Não foi tocado: `RideOfferParser.kt` (outro trabalho em andamento),
`RESUMO_CORRECAO.md`, versão do app, nome do pacote, permissões, nada de
Firebase/servidor.

## 5. Proposta exata da mudança no GIRO PRO NEXUS (AGUARDANDO APROVAÇÃO DO LUCIANO — NÃO APLICADA)

Criar uma ação nova no Nexus, `importleitor`, que recebe o arquivo JSON
do Leitor e devolve um resumo do que foi importado. Nenhum dado existente
é apagado ou sobrescrito.

**Entrada da ação** (o arquivo que o Leitor exporta):
`{origemApp, versao, formato, exportadoEm, periodo, corridas[],
custosConfigurados, gastos[]}` — o mesmo envelope da seção 1.

**Regras da ação, na ordem:**

1. Recusar o arquivo se `formato` não for `"giro-leitor-corridas"` ou se
   `versao` não for `2` (aceitar `2` com ou sem os campos novos; se
   `diaTurno` ou `valorBrutoCentavos` faltarem, calcular: dia a partir de
   `dataHoraIso` com a regra da virada; centavos = arredondar
   `valorBruto × 100`).
2. Para cada corrida em `corridas`, pular (e contar no resumo) se:
   - `situacao` não for `"CONCLUIDA"` ou `receitaConfirmada` não for
     `true` → contar como `ignoradasOfertas` / `ignoradasAceitas` /
     `ignoradasRecusadas`, conforme a situação;
   - `valorBruto` for zero ou negativo;
   - `idUnico` já estiver na lista `leitorImportedIds` guardada no Nexus
     → contar como `duplicatasIgnoradas`.
3. Traduzir o app: `"Uber"` → `"uber"`, `"99"` → `"99"`,
   `"inDrive"` → `"indrive"`, qualquer outro → `"other"`.
4. Dia do turno: usar `diaTurno` quando vier no arquivo; se não vier,
   tirar da `dataHoraIso` (hora local) com a regra da virada
   (00:00–03:59 = dia anterior).
5. Somar por (dia + app): `amountCents` = soma de `valorBrutoCentavos`,
   `rides` = quantidade de corridas concluídas. Somar esses valores às
   entradas que o turno daquele dia já tiver para o mesmo app (nunca
   substituir o que já está lá).
6. Se o turno do dia não existir, criar um turno novo com:
   `startAtMs` = instante da primeira concluída do dia,
   `endAtMs` = instante da última concluída do dia,
   `manualHoursMs` = vazio (não inventar horas),
   `kmTotal` = soma do `kmTotal` das concluídas **só se o turno estiver
   sem km** (é o km das corridas, não o km total do dia),
   `notes` = `"Importado do Giro Leitor em <data>: N corridas concluídas
   — horas não registradas, confirme no fechamento."`
   Se o turno já existir, só somar as entradas e acrescentar essa linha
   às observações.
7. Guardar cada `idUnico` importado na lista `leitorImportedIds` do Nexus
   (tabela nova, só para deduplicação). Guardar também cada corrida
   concluída numa tabela nova `leitorRides` com
   `{idUnico, date, hour, app, amountCents, kmTotal, minutesTotal,
   regiao, origem, destino, dadosIncompletos}` — é ela que vai permitir,
   depois, a análise de rentabilidade por horário, por região e por app
   com dados reais. Corridas com `dadosIncompletos` entram no faturamento
   (o valor foi confirmado), mas ficam marcadas para não contaminar as
   médias de R$/km e R$/hora. Sem essa tabela, a importação funciona, mas
   a inteligência por horário/região continua dependendo só do Pulso.
8. Despesas (`gastos`): cada gasto vira despesa do turno da sua data
   (`description` = observação ou categoria, `category` = categoria,
   `amountCents` = valor × 100), **só quando o turno daquele dia
   existir**. Quando não existir, contar como `gastosIgnorados` no resumo
   e não criar turno só por causa do gasto.
9. `custosConfigurados`: **nunca** aplicar no carro nem nas metas do
   Nexus. Mostrar no resumo apenas como referência.
10. Devolver o resumo: `{corridasImportadas, duplicatasIgnoradas,
    ignoradasOfertas, ignoradasAceitas, ignoradasRecusadas,
    turnosAlterados, gastosImportados, gastosIgnorados, avisos[]}` — e
    mostrar esse resumo na tela, para o Luciano conferir.

**Na tela do Nexus (junto com a ação):** um botão em Ajustes → Backup,
"Importar do Giro Leitor", que abre o seletor de arquivo .json, roda a
ação e mostra o resumo. Nada muda sem o resumo na tela.

**O que esta proposta NÃO faz:** não mexe em turnos, contas, abastecimentos
ou metas que já existem; não aceita arquivo de outro formato; não importa
custos do Leitor; não inventa horas nem km do dia.

## 6. Teste de ida e volta (round-trip)

Teste novo: `app/src/test/java/com/example/LeitorNexusExportTest.kt`
(3 testes). Rodado na JVM com o compilador Kotlin e um harness local
(`kotlinc`, sem Gradle, que não funciona neste computador), junto com os
35 testes do parser que já existiam. **Resultado: 38 testes passaram,
0 falharam** — nenhuma regressão.

O teste de ida e volta usa 5 corridas reais do parser:
2 concluídas (Uber R$ 30,06 e 99 R$ 11,20), 1 aceita-não-concluída
(Uber R$ 26,80), 1 recusada (99 R$ 12,00) e 1 oferta só vista de
madrugada (Uber R$ 32,00, 01:30). A corrida 99 concluída foi marcada
como "já importada" antes do teste.

Resultado da simulação das regras da seção 5 sobre o arquivo exportado:

| | Esperado | Obtido |
|---|---|---|
| Corridas importadas (novas) | 1 | 1 |
| Duplicatas ignoradas | 1 | 1 |
| Aceitas ignoradas (não é receita) | 1 | 1 |
| Recusadas ignoradas | 1 | 1 |
| Ofertas vistas ignoradas | 1 | 1 |
| Total no Nexus | 2026-12-05 Uber: R$ 30,06 (1 corrida) | igual |
| Reimportar o mesmo arquivo | 0 novas, 2 duplicatas | igual |

Também testado: `diaTurno` da oferta da 01:30 sai como `2026-12-04`
(dia anterior, certo); `valorBrutoCentavos` da Uber sai `3006`; a
fronteira 03:59 → dia anterior e 04:00 → próprio dia.

## 7. O que NÃO foi verificado (falta testar no aparelho de verdade)

- A ação `importleitor` do Nexus **não foi criada** — está só proposta
  aqui, aguardando o Luciano aprovar. Nenhuma mudança foi aplicada no
  artefato `giro-pro-nexus`.
- Nenhum APK foi gerado aqui (o Gradle não funciona neste computador e o
  projeto precisa de bibliotecas que não dá para baixar offline). O
  código do Leitor precisa ser compilado pelo GitHub Actions, como antes.
- A guarda contra releitura (`RideRepository.recordRide`) e a troca das
  chamadas de exportação **não foram compiladas** aqui (precisam de
  Android/Room/Compose). Foram revisadas por leitura; o código novo de
  domínio e o teste **foram** compilados e rodados (38 testes, 0 falhas).
- Nunca testado num aparelho de verdade: não dá para confirmar aqui que
  a leitura de acessibilidade do Uber Driver entrega o texto, que o
  arquivo .json abre no celular, nem que a importação no Nexus roda sem
  erro. O primeiro teste real é no celular/tablet do Luciano, com o APK
  gerado pelo Actions.
- A situação `EXPIRADA` não existe no Leitor (ver seção 3, item 11).
- O `idUnico` continua sendo por leitura, não por corrida: se a mesma
  oferta for lida com mais de 5 minutos de diferença (ex.: o cartão
  ficou muito tempo na tela), ela ainda pode virar dois registros. A
  guarda de 5 minutos cobre o caso comum (vários disparos em segundos).
