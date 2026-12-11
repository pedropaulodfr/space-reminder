# Notificações — Space Reminder

Mecanismo compatível com Android 5.1 (API 22): `AlarmManager.setExact(RTC_WAKEUP)` + `BroadcastReceiver` + `NotificationCompat`.
Sem Notification Channels (não existem na API 22), sem WorkManager, sem serviço permanente.

## Como funciona

1. **Um único alarme exato por vez** (`NotificationEngine.scheduleNext`): o próximo horário diário de avisos
   (06:00 por padrão) ou o "Mais tarde" mais próximo, o que vier primeiro.
2. Quando o alarme dispara, `AlarmReceiver` chama `NotificationEngine.reconcile()`:
   - garante as ocorrências do mês atual e do seguinte;
   - pergunta ao planejador puro (`domain/notifications/NotificationPlanner.kt`) o que é devido **hoje**;
   - grava cada aviso em `notification_events`; o índice único recusa repetidos e **só o que foi gravado é exibido**;
   - cancela notificações de itens que já foram pagos, concluídos ou desativados (`cancelStale`);
   - agenda o próximo alarme.
3. O mesmo `reconcile` roda ao abrir o app, na virada do dia (com o painel aberto), após qualquer cadastro/edição,
   após mudar ajustes, e no `BootReceiver` (reinício, troca de data/hora/fuso e atualização do app).

## Regras de aviso

| Situação | Tipo | Quando |
|---|---|---|
| Faltam 1..N dias (N = antecedência do item, ou padrão global de 3) | `ADVANCE` | horário dos avisos |
| Vence hoje | `DUE` | horário dos avisos |
| Venceu e não foi pago/concluído | `OVERDUE` | horário dos atrasados, **todo dia** até resolver |
| "Mais tarde" | `SNOOZE` | agora + tempo configurado (60 min por padrão) |

Exemplo: conta no dia 10 com 3 dias de antecedência → avisos nos dias 7, 8, 9 (antecipados), 10 (vencimento) e 11, 12, … (atraso).

- Antes de exibir, o estado atual é conferido (itens pagos, concluídos, inativos ou com notificações desligadas não geram aviso).
- **Recuperação:** se o aparelho estava desligado no horário, o aviso do dia sai assim que o app ou o sistema rodar
  `reconcile` no mesmo dia (abertura do app ou reinício).
- Ao pagar/concluir (no painel, na lista ou na notificação) a notificação daquele item é cancelada na hora e os "Mais tarde"
  pendentes dele são cancelados.
- Só a primeira notificação de um lote toca som/vibra; as demais entram em silêncio.

## Ações rápidas

`NotificationActionReceiver`:
- **Paga** (contas) / **Concluído** (avulsos): registra o pagamento/conclusão, cancela a notificação, atualiza telas abertas.
- **Mais tarde**: cancela a notificação e agenda um `SNOOZE` (`notification_events.state = SCHEDULED`).

Ids de notificação estáveis por item: `1.000.000 + id da ocorrência` (contas) e `2.000.000 + id` (avulsos) — um aviso novo do
mesmo item substitui o anterior em vez de empilhar.

## Limitações conhecidas

- **Forçar parada** (Configurações > Apps > Forçar parada) apaga todos os alarmes do app no Android; eles voltam quando o app é aberto.
  `am kill`/fechar pela lista de recentes **não** apaga (verificado no Moto G).
- **Fuso horário do Moto G:** a tabela de fusos de 2015 ainda aplica horário de verão em `America/Sao_Paulo`. O aparelho
  usa `America/Buenos_Aires` (GMT−03:00) desde 10/12/2026; religar o fuso automático traria o erro de 1 hora de volta.
- O app não lê as notificações já exibidas (`getActiveNotifications` só existe na API 23+); por isso o cancelamento usa os ids
  estáveis e os eventos gravados.
