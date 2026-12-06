# Visão: GIRO LEITOR + GIRO PRO NEXUS — sistema de inteligência para motoristas de aplicativo

Ideia original do Luciano, recuperada em 06/12/2026. O GIRO LEITOR captura os dados das corridas enquanto ele trabalha e entrega essas informações ao GIRO PRO NEXUS para análise — em vez de digitar tudo manualmente.

## 1. GIRO LEITOR — captura de dados

Aplicativo Android separado que lê as informações da tela da Uber, 99 e inDrive via acessibilidade do Android.

O que capturar:

| Informação | O que registrar |
|---|---|
| Plataforma | Uber, 99 ou inDrive |
| Valor | Valor oferecido pela corrida |
| Distância | Quilômetros da viagem |
| Tempo | Duração estimada |
| Localização | Origem e destino |
| Horário | Momento da oferta |
| Resultado | Aceita, recusada ou expirada |
| Histórico | Corridas efetivamente realizadas |

Requisitos: leve (funcionar bem em aparelhos com pouca RAM), histórico completo.

## 2. GIRO PRO NEXUS — inteligência e análise

Recebe os dados, organiza o histórico e calcula para melhorar as decisões:

- Rentabilidade por horário: quais horários pagam melhor.
- Rentabilidade por região: onde os resultados são melhores.
- Comparativo Uber x 99 x inDrive: qual plataforma entrega mais resultado.
- Análise de ofertas: padrões de valores, km e tempos.
- Taxa de aceitação: comportamento das ofertas e das decisões.
- Histórico de produtividade: comparar dias, semanas e períodos.
- Inteligência operacional: oportunidades e horários pouco rentáveis.

Exemplo ilustrativo (números fictícios): R$ 68/h num período — Uber R$ 52/h, 99 R$ 72/h, inDrive R$ 43/h → naquele período, a 99 teve melhor rentabilidade por hora.

## 3. Integração — transferência por arquivo JSON (offline)

Decisão técnica: **não depender de Firebase, servidor ou internet** para transferir os dados.

Fluxo:

1. GIRO LEITOR captura e armazena as informações.
2. Luciano toca em um botão para exportar.
3. Gera um arquivo JSON organizado e versionado.
4. Ele importa esse arquivo no GIRO PRO NEXUS.
5. O Nexus identifica os registros novos e atualiza o histórico.
6. Corridas já importadas não são duplicadas.

Previsto: IDs únicos para cada registro e importação incremental. Importante porque o Android não permite que um app HTML acesse diretamente o `localStorage` de outro aplicativo.

## 4. Decisões do projeto

- GIRO LEITOR é um aplicativo Android separado.
- Desenvolvimento iniciado no Google AI Studio e levado para o ambiente Cloud.
- Distribuição por APK (sideload, sem Play Store).
- Leve, sem exigir muita RAM.
- Leitura de Uber, 99 e inDrive.
- Histórico completo.
- Exportação com um clique.
- Integração offline com o GIRO PRO NEXUS.
- Sem Firebase ou servidor para essa transferência.

## 5. Visão do projeto completo

GIRO PRO NEXUS = central de inteligência do motorista. GIRO LEITOR = captura automática. Juntos: base de corridas → inteligência → análise de rentabilidade → estratégia → decisão operacional.

Objetivo final: o Nexus aprender com o próprio histórico de trabalho e ajudar a responder:

- Qual horário vale mais a pena trabalhar?
- Qual região entrega melhor faturamento por hora?
- Quando compensa priorizar a 99 ou a Uber?
- Quais ofertas prejudicam a produtividade?
- Quando é melhor continuar trabalhando ou encerrar o turno?

## Observação importante

Capturar uma oferta não significa saber se ela foi concluída. É preciso diferenciar **oferta**, **corrida aceita** e **corrida efetivamente finalizada** para não contaminar os cálculos.

Essência: GIRO LEITOR coleta os dados; GIRO PRO NEXUS transforma os dados em decisões para aumentar o lucro por hora.
