# Arquitetura — Space Reminder

Android nativo, Kotlin, layouts XML, AndroidX AppCompat. Sem Compose, sem Material Components, sem Firebase, sem rede.

## Versões (escolhidas e verificadas para a API 22)

| Item | Versão | Motivo |
|---|---|---|
| minSdk | 22 | Moto G XT1033 com Android 5.1 |
| compileSdk / targetSdk | 36 | SDK instalado; o target alto não afeta o comportamento no 5.1 (as restrições novas só valem nas versões novas) |
| Android Gradle Plugin | 8.13.2 | Compatível com Gradle 8.13 e JDK 17 |
| Gradle (wrapper) | 8.13 | |
| Kotlin | 2.2.21 | |
| androidx.appcompat | 1.7.0 | Última linha com minSdk 21 |
| androidx.core-ktx | 1.13.1 | Última linha com minSdk 19/21 |
| Testes | JUnit 4.13.2, org.json 20240303 (só testes) | |

Dependências de execução: **apenas appcompat e core-ktx**. APK release com R8 (minify + shrinkResources).

## Pacotes

```text
com.spacedev.reminder/
├── App.kt                      inicialização (gera ocorrências do mês)
├── MainActivity.kt             painel (retrato e paisagem)
├── data/
│   ├── database/Db.kt          esquema SQLite + migrações
│   ├── models/Models.kt        RecurringCommitment, Occurrence, OneTimeCommitment, AppSettings
│   └── repositories/           Repository (acesso a dados, transações) e Backup (JSON)
├── domain/                     regras puras, sem Android — cobertas por testes unitários
│   ├── recurrence/Day.kt       Day/YearMonth (java.time não existe na API 22), último dia do mês, bissextos
│   ├── commitments/Status.kt   estados (atrasada, hoje, em breve, pendente, paga) e textos
│   ├── dashboard/Dashboard.kt  monta o modelo do painel (ordem, contadores, régua)
│   └── notifications/NotificationPlanner.kt  decide quais avisos são devidos
├── services/
│   ├── NotificationEngine.kt   alarme único, registro sem duplicação, exibição, cancelamento
│   └── ScreenSchedule.kt       ligar/bloquear a tela (modo painel)
├── receivers/Receivers.kt      Alarm, NotificationAction, Boot, Screen, Admin
├── ui/
│   ├── Common.kt               BaseActivity (tema, orientação, navegação, "Desfazer"), Palette, MonthRulerView
│   ├── Screen.kt               base das telas de lista/formulário/ajustes
│   ├── recurring/ one_time/ history/ settings/
└── utils/Utils.kt              Money (centavos ↔ "R$ 1.284,90"), Clock, Fmt, PI_FLAGS, AppEvents
```

Debug apenas (`src/debug`): `DebugSeedReceiver` para gerar os dados do protótipo e antecipar horários durante os testes no
Moto G. **Não entra no APK release.**

## Decisões

- **Painel sem RecyclerView**: linhas infladas em `LinearLayout` (no máximo algumas dezenas), menos memória e inicialização mais rápida.
- **Só o bloco de contas rola** (`ScrollView` com peso), com o indicador "+N abaixo"; cabeçalho, contadores, régua e avulsos
  urgentes ficam fixos. Com mais de 5 contas em aberto, linhas compactas de 36 dp. Pagas viram uma linha-resumo.
- **Régua do mês** desenhada em `Canvas` (uma view, sem animação).
- **Sem animações no painel**; feedback de pagamento por barra "Desfazer" de 4 s.
- **Navegação** por atividades de aba sem transição; o painel é sempre a raiz (`singleTask`).
- **Tema e orientação** lidos das configurações em `onCreate` e reaplicados em `onResume`.
- **Configurações** no SQLite (`app_settings`), com cache em memória, para entrarem no backup junto com os dados.
- **Relógio** atualizado por `ACTION_TIME_TICK` só enquanto o painel está visível.
- **Eventos de dados** (`AppEvents`) atualizam telas abertas quando uma ação da notificação muda algo.

## Fluxos principais

```text
Alarme 06:00 ─▶ AlarmReceiver ─▶ NotificationEngine.reconcile
                                   ├─ ensureOccurrences
                                   ├─ NotificationPlanner.plan (o que é devido hoje)
                                   ├─ INSERT notification_events (índice único) ─▶ só novos ─▶ NotificationCompat
                                   ├─ cancelStale (pagos/concluídos)
                                   └─ setExact(próximo horário ou "Mais tarde")

Ação "Paga" ─▶ NotificationActionReceiver ─▶ setPaid ─▶ cancela notificação ─▶ AppEvents ─▶ painel atualiza

Reinício ─▶ BootReceiver ─▶ reconcile + ScreenSchedule.reschedule (+ abre o painel se dentro do horário)

22:00 ─▶ ScreenReceiver(OFF) ─▶ lockNow()      06:00 ─▶ ScreenReceiver(ON) ─▶ WakeLock ─▶ painel sobre o bloqueio
```
