# Programação da tela (modo painel) — Space Reminder

Separada das notificações (`services/ScreenSchedule.kt` × `services/NotificationEngine.kt`): desligar o modo painel nunca
afeta os avisos.

## Comportamento

| Momento | O que acontece |
|---|---|
| Horário de ligar (06:00) | Alarme `RTC_WAKEUP` → `ScreenReceiver` → WakeLock temporário (10 s, `ACQUIRE_CAUSES_WAKEUP`) → abre o painel por cima da tela de bloqueio |
| Dentro do horário | O painel mantém a tela acesa (`FLAG_KEEP_SCREEN_ON`, `SHOW_WHEN_LOCKED`, `TURN_SCREEN_ON`, `DISMISS_KEYGUARD`), reavaliado a cada minuto |
| Horário de desligar (22:00) | Alarme → `DevicePolicyManager.lockNow()` → a tela bloqueia e apaga |
| Fora do horário | As flags são retiradas; a tela segue o tempo limite do Android |
| Reinício do aparelho | `BootReceiver` reagenda os dois alarmes; se o reinício ocorrer dentro do horário, o painel é aberto |

Os dois alarmes são reagendados para o dia seguinte toda vez que disparam (funcionamento diário).
O painel esconde a barra de status; a barra de navegação continua visível.

## Device Admin

Desligar a tela sem root exige o administrador do dispositivo com **uma única política: `force-lock`**
(`res/xml/device_admin.xml`). Autorizado pelo usuário em 10/12/2026 e ativado pelo fluxo do app
(Ajustes > Permissão para bloquear a tela > tela do sistema "Ativar").

- Sem a permissão, o desligamento é registrado como ignorado no log e a tela apaga apenas pelo tempo limite do Android.
- **Para desinstalar o app é preciso remover a permissão antes** (Ajustes do app > Permissão para bloquear a tela > Remover,
  ou Configurações do Android > Segurança > Administradores do dispositivo).

## Limitações

- Se o aparelho tiver PIN/padrão, às 06:00 o painel aparece por cima do bloqueio, mas o restante do sistema continua bloqueado.
- Fora do horário, a tela pode ser ligada pelo botão; o painel não a apaga de novo sozinho (usa o tempo limite do Android).
  Recomenda-se deixar o tempo limite em 1 minuto (Configurações > Tela > Suspensão).
- O horário segue o relógio do aparelho — ver a nota sobre fuso horário no README.

## Botões do Android no painel
Só o painel usa o modo imersivo (`SYSTEM_UI_FLAG_IMMERSIVE_STICKY`), reaplicado a cada retorno de foco. Deslizar a partir da borda mostra os botões por alguns segundos. As demais telas mantêm os botões visíveis.
