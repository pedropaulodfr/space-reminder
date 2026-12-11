# Banco de dados — Space Reminder

SQLite local (`space_reminder.db`), acessado por `SQLiteOpenHelper` (`data/database/Db.kt`), sem ORM.
Chaves estrangeiras ligadas em `onConfigure` (`PRAGMA foreign_keys = ON`).

## Convenções

| Item | Regra |
|---|---|
| Datas | ISO 8601 em texto: dia `AAAA-MM-DD`, mês de referência `AAAA-MM`, instantes `AAAA-MM-DDTHH:MM:SS±hh:mm` |
| Dinheiro | Centavos em `INTEGER` (`amount_cents`); nunca ponto flutuante |
| Booleanos | `INTEGER` 0/1 com `CHECK` |
| Transações | Gravações compostas usam `Repository.tx {}` (begin/setSuccessful/end) |

## Tabelas

### recurring_commitments — o cadastro da conta mensal
`id`, `name` (obrigatório, não vazio), `due_day` (1–31), `amount_cents` (opcional, ≥ 0), `description`, `category`,
`active` (0/1), `notify` (0/1), `advance_days` (NULL = padrão global; 0–30), `start_month` (`AAAA-MM`), `created_at`, `updated_at`.

**Não existe campo de pagamento aqui.** O pagamento pertence à ocorrência mensal.

### recurring_occurrences — um registro por conta e por mês
`id`, `commitment_id` → `recurring_commitments(id)` **ON DELETE CASCADE**, `ref_month` (`AAAA-MM`), `due_date` (data real,
já ajustada para o último dia do mês quando o dia configurado não existe), `amount_cents` (cópia do valor no momento da geração),
`paid_at` (NULL = não paga), `created_at`.

- `UNIQUE(commitment_id, ref_month)` — impede duas ocorrências do mesmo mês.
- Índices: `idx_occ_due(due_date)`, `idx_occ_unpaid(paid_at, due_date)`.
- Geração: `Repository.ensureOccurrences()` cria, com `INSERT OR IGNORE`, todos os meses de `start_month` até o mês seguinte ao atual.
  Roda na abertura do app, a cada virada de dia, a cada alarme e após salvar uma conta.

### one_time_commitments — compromissos avulsos
`id`, `title` (obrigatório), `date`, `time` (`HH:MM` ou NULL), `description`, `priority` (0 baixa, 1 média, 2 alta),
`amount_cents`, `notify`, `advance_days`, `completed_at` (NULL = pendente), `created_at`, `updated_at`.
Índice `idx_one_time_open(completed_at, date)`. Concluir preenche `completed_at` (arquivamento); excluir apaga o registro e seus eventos.

### notification_events — registro de avisos
`id`, `item_kind` (`R` conta / `O` avulso), `item_id`, `occurrence_id` (0 para avulsos), `type` (`ADVANCE`, `DUE`, `OVERDUE`, `SNOOZE`),
`slot_day` (dia a que o aviso se refere), `scheduled_at`, `delivered_at`, `state` (`SCHEDULED`, `DELIVERED`, `CANCELLED`, `SKIPPED`), `created_at`.

- Índice único parcial `idx_notif_once(item_kind, item_id, occurrence_id, type, slot_day) WHERE type <> 'SNOOZE'`:
  **o próprio banco recusa um segundo aviso igual no mesmo dia**. O app só exibe a notificação quando a inserção foi aceita.
- Avisos diários são gravados já como `DELIVERED` (são exibidos na hora em que são registrados). Adiamentos ("Mais tarde")
  nascem `SCHEDULED` e passam a `DELIVERED`, `SKIPPED` (item já resolvido) ou `CANCELLED` (item pago/concluído antes).
- Limpeza: eventos com mais de 365 dias são apagados (`pruneEvents`).

### app_settings — configurações
`key` (PK), `value` (texto). Chaves: `theme`, `orientation`, `notify_minutes`, `overdue_minutes`, `default_advance_days`,
`snooze_minutes`, `panel_enabled`, `screen_on_minutes`, `screen_off_minutes`. Ausente = valor padrão (`AppSettings`).

## Regras de edição que preservam o histórico

| Ação | Efeito |
|---|---|
| Editar dia ou valor | Só ocorrências **não pagas** do mês atual em diante recebem o novo dia/valor. Pagas e meses passados mantêm a cópia original. |
| Desativar | O cadastro fica `active = 0`; ocorrências não pagas do mês atual em diante são removidas. As pagas e as de meses anteriores ficam. |
| Reativar | `start_month` passa a ser o primeiro mês ainda não vencido; meses do período inativo não são recriados. |
| Pagar / desfazer | Só altera `paid_at` daquela ocorrência. |

## Migrações

`Db.VERSION = 1`. Cada mudança futura incrementa a versão e acrescenta uma lista de comandos em `Db.MIGRATIONS[versãoDeOrigem]`;
`onUpgrade` executa os passos em ordem dentro da transação que o `SQLiteOpenHelper` já abre. Não houve migração até agora
(versão inicial), portanto o caminho de migração ainda **não foi exercitado** com dados reais.

## Backup (JSON)

`data/repositories/Backup.kt`. Formato:

```json
{ "format": "space-reminder-backup", "version": 1, "schema_version": 1, "generated_at": "…",
  "recurring_commitments": [ … ], "recurring_occurrences": [ … ], "one_time_commitments": [ … ],
  "notification_events": [ … ], "app_settings": [ … ] }
```

Restauração: valida formato, versão (recusa versões mais novas que o app) e seções obrigatórias; mostra um resumo e pede
confirmação; então **substitui** todos os dados numa única transação, mantendo os ids originais (por isso não há duplicação).
Qualquer registro inválido desfaz tudo e mostra a mensagem em português.
