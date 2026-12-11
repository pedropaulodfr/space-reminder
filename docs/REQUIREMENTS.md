# Requisitos — Space Reminder

Situação de cada requisito do documento mestre **no estado atual da implementação**.
Legenda: ✅ implementado e verificado no Moto G · 🟡 implementado, verificação parcial · ⛔ não implementado / limitação.
O detalhe de cada verificação está em [TEST_PLAN.md](TEST_PLAN.md).

## Painel (tela principal)
| Requisito | Situação |
|---|---|
| Data, dia da semana e hora visíveis | ✅ |
| Contadores de atrasadas, que vencem hoje e próximos 7 dias | ✅ |
| Todas as contas mensais ativas com vencimento e status, sem rolagem | ✅ (até 6 em aberto + linha de pagas cabem; com mais, só o bloco de contas rola, com "+N abaixo") |
| Avulsos mais urgentes (2 em retrato, 4 em paisagem) + "Ver todos" | ✅ |
| Retrato e paisagem (duas colunas) | ✅ |
| Nenhuma conta escondida em silêncio | ✅ (pagas viram linha-resumo; excesso indicado) |
| Toque marca paga/concluído com "Desfazer"; toque longo edita | ✅ |

## Contas recorrentes
| Requisito | Situação |
|---|---|
| Nome e dia obrigatórios; valor, descrição, categoria opcionais; ativa/inativa; aviso individual | ✅ |
| Ocorrência independente por mês, `UNIQUE(conta, mês)` | ✅ |
| Estados pendente / vence hoje / atrasada / paga | ✅ |
| Pagamento antecipado, após vencimento, desfazer | ✅ |
| Edição sem alterar meses passados ou pagos | ✅ (regra no repositório; teste de unidade da recorrência; edição verificada no aparelho) |
| Desativar sem apagar histórico | ✅ |
| Dias 29–31 → último dia do mês; bissextos | ✅ (testes unitários) |

## Avulsos
| Requisito | Situação |
|---|---|
| Título e data obrigatórios; horário, descrição, prioridade, valor, avisos | ✅ |
| Ordem por proximidade e prioridade | ✅ |
| Concluir → sai do painel, vai ao histórico, cancela avisos | ✅ |
| Excluir com confirmação | ✅ |

## Notificações
| Requisito | Situação |
|---|---|
| Antecipadas (antecedência individual + padrão global) | ✅ |
| No vencimento e diárias após vencimento, 06:00 editável | ✅ |
| Ações Paga / Concluído / Mais tarde | ✅ |
| Sem duplicação; cancelamento após pagamento; validação antes de exibir | ✅ |
| Funciona com app fechado e tela desligada | ✅ |
| Reconstrução após reinício | ✅ |
| Sem Notification Channels, sem WorkManager | ✅ |

## Modo painel
| Requisito | Situação |
|---|---|
| Ligar e bloquear em horários editáveis, todos os dias, desativável | ✅ |
| Device Admin só com bloqueio de tela, autorizado | ✅ |
| Separado das notificações | ✅ |

## Ajustes, backup e plataforma
| Requisito | Situação |
|---|---|
| Tema claro/escuro, orientação automática/vertical/horizontal | ✅ |
| Horários de avisos e da tela, antecedência padrão, "Mais tarde" | ✅ |
| Backup e restauração JSON com validação | ✅ (arquivo inválido: testes automatizados; ver TEST_PLAN #36) |
| Kotlin + XML + AppCompat + SQLite, minSdk 22, sem Compose/Firebase | ✅ |
| Funciona offline, sem conta | ✅ |

## Ajustes pedidos após a entrega
- ✅ A seção "Avulsos" do painel só aparece quando há compromisso pendente.
- ✅ Valor digitado em paisagem é gravado como aparece (TEST_PLAN #43).
- ✅ O painel oculta os botões do Android (modo imersivo); deslizar a borda os mostra (TEST_PLAN #46).
- ✅ Pagamento ou conclusão feitos por engano podem ser desfeitos tocando no item do Histórico (TEST_PLAN #47).

## Pendências e limitações conhecidas
- Funcionamento em **dias consecutivos** e **uso prolongado** ainda não observados no aparelho (TEST_PLAN #37–#38).
- **Fuso horário do aparelho** ajustado manualmente para GMT−03:00 sem horário de verão (Buenos Aires); ver README.
- Migração de banco só será exercitada quando houver a versão 2 do esquema.
