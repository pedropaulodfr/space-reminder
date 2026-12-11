# Plano e registro de testes — Space Reminder

**Dispositivo:** Motorola Moto G XT1033, Android 5.1 (API 22), conectado por USB.
**Emulador:** não utilizado em nenhuma etapa.
**Data da execução:** 10/12/2026 (horário do aparelho, que estava 1 h adiantado por causa do fuso — ver README).
**Build testado:** debug 1.0.0 nos testes funcionais; release 1.0.0 (mesmo código, com R8) na verificação final (#41).

Classificação: **Aprovado no Moto G físico** · **Reprovado no Moto G físico** · **Não executado** · **Bloqueado por limitação técnica**.
Tipo: **Auto** = teste automatizado (JUnit na JVM) · **Manual** = executado no aparelho via ADB (toques, screenshots, logcat, dumpsys).

Os dados de teste foram gerados por um receptor que existe **só no build debug** (`DebugSeedReceiver`), reproduzindo as contas e
avulsos do protótipo; horários de painel/avisos foram antecipados para minutos à frente pelo mesmo receptor.

## Testes automatizados (JVM) — 25 testes, 0 falhas

`app/src/test/java/com/spacedev/reminder/DomainTest.kt`, comando `gradlew :app:testDebugUnitTest`.

| Área | O que cobre |
|---|---|
| Datas | dia da semana (10/12/2026 = quinta), dia 31 em meses de 30 dias, fevereiro 28/29, anos bissextos (1900, 2000, 2024, 2100) |
| Recorrência | mês inicial (vencimento já passou → mês seguinte), meses a gerar |
| Estados | atrasada / hoje / em breve / pendente / paga e textos ("5 dias atraso", "Vence hoje", "Paga 02/12") |
| Painel | ordem por urgência, mês mais antigo em aberto, pagar um mês não altera outro, ordem dos avulsos |
| Notificações | antecipadas nos dias 7, 8, 9, vencimento no 10, atraso depois; nada antes do horário; sem duplicação; itens pagos/desligados silenciosos; avulso até concluir; próximo horário |
| Dinheiro | formatação "R$ 1.284,90" e leitura de "1.284,90", "89,4", "89.40", valores inválidos |
| Backup | recusa arquivo não-JSON, de outro app, de versão mais nova, com seção faltando; resumo do arquivo válido |

## Testes no Moto G físico

| # | Funcionalidade | Procedimento | Esperado | Obtido | Evidência | Situação |
|---|---|---|---|---|---|---|
| 1 | Instalação e abertura | `adb install -r`, `am start -W` | Abre sem erro | Abriu; 1ª abertura 853 ms | logcat | Aprovado no Moto G físico |
| 2 | Tempo de inicialização a frio | 3× `am kill` + `am start -W` | Rápido | 1159 / 1076 / 1081 ms | `TotalTime` | Aprovado no Moto G físico |
| 3 | Memória | `dumpsys meminfo` com painel aberto | Baixo consumo | PSS ≈ 35–40 MB; heap Java ≈ 12 MB; 175 views | dumpsys | Aprovado no Moto G físico |
| 4 | Cadastro de conta (formulário) | Toques + `input text`: Internet, dia 10, 119,90, Serviços | Salva e aparece no painel | Salvou; "Vence hoje" | screenshot | Aprovado no Moto G físico (após correção 1) |
| 5 | Painel retrato, tema escuro, dados do protótipo | 6 contas + 6 avulsos | Tudo visível sem rolar | Igual ao protótipo; contadores 2/1/2 | screenshot | Aprovado no Moto G físico |
| 6 | Painel paisagem, escuro e claro | Ajustes > Orientação > Horizontal | Duas colunas, tudo visível | Conferido nos dois temas | screenshot | Aprovado no Moto G físico (após correção 5) |
| 7 | Painel retrato, tema claro | Ajustes > Tema > Claro | Cores do tema claro aprovado | Conferido | screenshot | Aprovado no Moto G físico |
| 8 | Excesso de contas (11) | Seed "overflow" | Linhas compactas, só o bloco de contas rola, "+N abaixo" | "+5 abaixo"; contadores e régua fixos; ao rolar até o fim o indicador some | screenshots | Aprovado no Moto G físico |
| 9 | Textos cortados / legibilidade | Inspeção de todas as telas | Sem cortes nos dados essenciais | Sem cortes; listas quebram em 2 linhas; título longo da notificação é truncado no modo recolhido (expandido mostra tudo) | screenshots | Aprovado no Moto G físico |
| 10 | Navegação entre telas | Barra inferior / trilho lateral | Troca sem atraso perceptível | OK nas 5 abas | dumpsys window | Aprovado no Moto G físico |
| 11 | Troca de tema repetida | 4 trocas seguidas | Sem travar | Travava (correção 3); depois 0 travamentos | logcat | Aprovado no Moto G físico |
| 12 | Orientação travada / automática | Vertical ↔ Horizontal pelos Ajustes | Todas as telas respeitam | Painel não respeitava (correção 4); depois OK | dumpsys display | Aprovado no Moto G físico |
| 13 | Pagar pelo painel + Desfazer | Toque na linha | Vira "Paga", barra Desfazer 4 s | OK | screenshot | Aprovado no Moto G físico |
| 14 | Notificação no vencimento (recuperação) | Cadastro de conta que vence hoje após 06:00 | Aviso imediato | "Internet vence hoje" com Paga / Mais tarde | screenshot | Aprovado no Moto G físico |
| 15 | Ação "Paga" na notificação | Toque em PAGA | Paga, notificação some, painel atualiza | OK ("1 de 1 pagas") | screenshot + dumpsys notification | Aprovado no Moto G físico |
| 16 | Antecipada / vencimento / atraso de uma vez | Seed com 7 itens devidos | 1 aviso por item, sem repetir | 7 avisos (2 atrasos, 1 hoje, 1 antecipado; avulsos 1/1/1) | logcat | Aprovado no Moto G físico |
| 17 | Notificações com app fechado e tela desligada | Horário dos avisos = 22:10; `am kill`; tela desligada pelo botão | Avisos às 22:10 | Disparou às 22:10:00 em processo novo; 7 avisos; tela continuou desligada | logcat + dumpsys | Aprovado no Moto G físico |
| 18 | Ausência de duplicação | Reabrir app, reinstalar, reiniciar no mesmo dia | Nenhum aviso repetido | Contagem estável (7) em todas as situações | dumpsys notification | Aprovado no Moto G físico |
| 19 | Cancelamento após conclusão | Concluir avulso pela lista | Notificação do item some | `2000013` removida na hora | dumpsys notification | Aprovado no Moto G físico |
| 20 | "Mais tarde" | Toque em MAIS TARDE | Some e volta após o tempo configurado | Some; alarme do adiamento passa à frente do diário | dumpsys alarm | Aprovado no Moto G físico |
| 21 | Adiamento disparando com app fechado | "Mais tarde" = 15 min (Ajustes); adiado às 22:17:29 | Aviso volta às 22:32:29 | Alarme às 22:32 em processo novo; "Cartão principal" voltou à gaveta | logcat + dumpsys notification | Aprovado no Moto G físico |
| 22 | Ordem na gaveta | Vários avisos | Atrasados no topo | Não seguia urgência (correção 7); depois atrasados → hoje → antecipados | screenshot | Aprovado no Moto G físico |
| 23 | Reinicialização | `adb reboot` | Alarmes refeitos; avisos do dia continuam visíveis; painel abre se dentro do horário | BOOT_COMPLETED ~1 min após o boot; 3 alarmes refeitos; 7 avisos reexibidos sem som; painel abriu | logcat + dumpsys | Aprovado no Moto G físico (após correção 6) |
| 24 | Atualização do app | `adb install -r` | Alarmes refeitos, avisos reexibidos | MY_PACKAGE_REPLACED; OK | logcat | Aprovado no Moto G físico |
| 25 | Painel: desligar no horário | Desligar = 22:03, app fechado | Tela bloqueia e apaga | 22:03: "screen locked"; Display OFF | logcat + dumpsys power | Aprovado no Moto G físico |
| 26 | Painel: ligar no horário | Ligar = 22:05, tela desligada | Tela liga e mostra o painel sobre o bloqueio | 22:05: Display ON, foco no painel | screenshot + dumpsys | Aprovado no Moto G físico |
| 27 | Painel sem Device Admin | Horário 22:00 antes de ativar | Registrar e não travar | "screen off skipped: device admin not active"; reagendado | logcat | Aprovado no Moto G físico |
| 28 | Ativar Device Admin | Ajustes > Permissão > Ativar | Tela do sistema só com "Bloquear a tela" | OK; ativo | screenshot + dumpsys device_policy | Aprovado no Moto G físico |
| 29 | Edição preserva histórico | Mudar valor 540 → 600 de conta paga em dezembro | Dez. pago mantém 540; jan. passa a 600 | Conferido em "Últimas ocorrências" | screenshot | Aprovado no Moto G físico |
| 30 | Desativação preserva histórico | Desligar "Conta ativa" | Sai do painel; pagamento continua no histórico | "Inativas · 1"; histórico mantém dezembro | screenshots | Aprovado no Moto G físico |
| 31 | Cadastro de avulso com data | Formulário + seletor de data | Salva na data escolhida | sáb 12/12, ordem correta | screenshot | Aprovado no Moto G físico |
| 32 | Exclusão com confirmação | Excluir compromisso | Pergunta; apaga item e aviso | OK | screenshot + dumpsys | Aprovado no Moto G físico |
| 33 | Histórico | Aba Histórico | Pagas e concluídos | OK | screenshot | Aprovado no Moto G físico |
| 34 | Backup (exportar) | Ajustes > Exportar > Downloads | Arquivo JSON válido | 10.597 bytes, formato e versão corretos | arquivo lido por ADB | Aprovado no Moto G físico |
| 35 | Restauração | Pagar Diarista após o backup; restaurar | Volta ao estado do backup | Diarista voltou a "5 dias atraso"; sem duplicação | screenshot | Aprovado no Moto G físico (após correção 8) |
| 36 | Restauração de arquivo inválido | Arquivo falso em Downloads | Mensagem de erro | O seletor do Android 5.1 não lista arquivos copiados por ADB; coberto pelos testes automatizados | — | Bloqueado por limitação técnica (no aparelho) |
| 37 | Funcionamento em dias consecutivos | — | Avisos e painel em vários dias seguidos | Exige dias reais de observação | — | Não executado |
| 38 | Uso prolongado | — | Memória estável por horas/dias | Exige observação longa | — | Não executado |
| 39 | Migração de banco | — | Upgrade de versão preserva dados | Só existe a versão 1 do esquema | — | Não executado |
| 40 | Aviso diário de atraso no dia seguinte | — | Novo aviso a cada dia | Coberto por teste automatizado; no aparelho exige esperar o dia seguinte | — | Não executado (no aparelho) |
| 41 | APK release instalado por cima do debug | `adb install -r` do release; dados de teste apagados; ajustes no padrão | Abre; alarmes 06:00 (avisos), 06:00 (ligar), 22:00 (desligar); Device Admin mantido | Conferido; desenho da tela em 391 ms | dumpsys alarm/device_policy + screenshot | Aprovado no Moto G físico (verificação rápida — os testes funcionais acima usaram o build debug) |
| 42 | Troca de fuso horário | Data e hora: America/Sao_Paulo → Buenos Aires | Relógio correto e alarmes refeitos | `TIMEZONE_CHANGED` recebido; 21:37 igual ao computador; alarmes em −03:00 (06:00 e 22:00) | logcat + dumpsys alarm + screenshot | Aprovado no Moto G físico |
| 43 | Valor digitado em paisagem | Editar Internet, digitar 90, recolher o teclado, salvar | Campo mostra e grava 90 | Antes: teclado mostrava "90" e o campo "9.0" (gravava R$ 9,00). Depois: 90 → R$ 90,00 | screenshots | Aprovado no Moto G físico (após correção 10) |
| 44 | Painel sem avulsos pendentes | Retrato e paisagem sem compromisso | Seção "Avulsos" não aparece; contas usam o espaço | Conferido nos dois layouts | screenshots | Aprovado no Moto G físico |
| 45 | Painel com 1 avulso | Criar "Teste" em retrato, conferir e excluir | Seção aparece e some após excluir | Conferido em retrato | screenshots | Aprovado no Moto G físico (paisagem com avulso: ver #6, antes desta mudança) |
| 46 | Painel sem botões do Android (modo imersivo) | Abrir o painel, deslizar a borda, apagar/acender a tela, ir a Contas e voltar | Botões ocultos no painel; aparecem ao deslizar e somem sozinhos; visíveis nas outras telas | Conferido em paisagem; dica única do Android na primeira vez | screenshots | Aprovado no Moto G físico |
| 47 | Desmarcar pelo Histórico | Tocar em um item pago/concluído, confirmar | Volta a pendente | Compromisso de teste reaberto; no pagamento de conta, conferida a pergunta e o Cancelar | screenshots | Aprovado no Moto G físico (confirmação em conta paga: Não executado) |

## Problemas encontrados no aparelho e correções

1. **Vírgula descartada no valor** — o teclado numérico do Android 5.1 ignora a vírgula: "119,90" virava 11990 (R$ 11.990,00). Correção: campo aceita explicitamente `0-9 , .`.
2. **Categorias cortadas na lateral** — a fileira de opções agora rola na horizontal.
3. **Travamento ao voltar ao painel após trocar o tema** (`Receiver not registered`) — registro do relógio protegido durante a recriação da tela.
4. **Painel ignorava a orientação escolhida** quando já estava aberto — orientação reaplicada ao retomar cada tela; "Automática" passou a respeitar a trava de rotação do sistema.
5. **"+2 mais adiante · … (20/…"** cortado em paisagem — data removida dessa linha.
6. **Avisos sumiam após reiniciar/atualizar** (o Android limpa a gaveta e a proteção contra duplicação impedia reexibir) — agora são reexibidos em silêncio, exceto os adiados.
7. **Ordem na gaveta** não seguia a urgência — prioridade por tipo (atraso > hoje > antecipado).
8. **Travamento após restaurar backup** (Toast com contexto da tela no AppCompat/API 22) — Toast com contexto da aplicação; dados já estavam restaurados.
9. Diálogos e seletores de data/hora com cores do sistema — passaram a usar a paleta aprovada. Teclado abria sozinho ao editar — agora só ao tocar no campo. Resumo do backup com "1 pagamentos" e data ISO — corrigido.
10. **Valor errado em paisagem** (relatado no uso real) — o teclado em tela cheia mantém uma cópia do texto sem ponto/vírgula, então o que se via não era o que o campo guardava. O campo de valor agora é digitado direto (sem tela cheia) e os botões Cancelar/Salvar se escondem enquanto o teclado ocupa a tela. Também: "1.284" passou a ser lido como mil duzentos e oitenta e quatro.

## Incidente durante os testes

Uma sequência de toques foi enviada quando o app não estava em primeiro plano (o ADB não pode abrir telas internas do app) e
caiu em **Configurações > Som e notificação** do aparelho. O **volume de mídia** pode ter sido alterado (ficou em 11/15; o valor
anterior é desconhecido). Nenhuma outra configuração foi alterada pelos registros. Depois disso, cada sequência confere a tela em
primeiro plano antes de tocar.
