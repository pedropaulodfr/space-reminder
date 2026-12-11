# Space Reminder

Aplicativo Android nativo que transforma um **Motorola Moto G (1ª geração, XT1033, Android 5.1)** num painel de parede para
contas mensais, compromissos avulsos e lembretes. Funciona offline, sem conta e sem servidor.

- **Painel:** data, hora, contadores (atrasadas / vencem hoje / próximos 7 dias), régua do mês, todas as contas do mês com status
  e os avulsos mais urgentes — sem rolar a tela, em retrato e em paisagem.
- **Contas recorrentes** com ocorrência independente por mês (dias 29–31 caem no último dia do mês; bissextos considerados).
- **Avulsos** com prioridade, horário e valor opcionais; concluir arquiva no histórico.
- **Notificações** antecipadas, no vencimento e diárias após o atraso, com ações **Paga / Concluído / Mais tarde**.
- **Modo painel:** liga a tela às 06:00 e bloqueia às 22:00 (editáveis).
- **Tema claro e escuro**, orientação automática/vertical/horizontal, **backup e restauração em JSON**.

## Instalar no Moto G

O APK não é versionado: gere-o com os comandos de "Compilar" (saída em `app/build/outputs/apk/release/app-release.apk`) (assinado com a chave de depuração local — serve para instalação
direta por APK, não para a Play Store).

```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

Depois de abrir o app pela primeira vez:
1. **Ajustes > Permissão para bloquear a tela > Ativar** (Device Admin, só a política de bloqueio) — necessária para o desligamento às 22:00.
2. Recomendado: Configurações do Android > Tela > Suspensão = 1 minuto (fora do horário do painel a tela segue esse tempo).
3. **Fuso horário:** o Android 5.1 deste aparelho usa uma tabela de fusos de 2015 que ainda aplica o horário de verão de
   Brasília (abolido em 2019), o que adiantava o relógio em 1 hora. Em 10/12/2026 o aparelho foi configurado com
   "Fuso horário automático" desligado e fuso **Buenos Aires (GMT−03:00, sem horário de verão)**, porque Recife não aparece
   na lista. Se o aparelho for restaurado ou o fuso automático for religado, refaça esse ajuste em Configurações > Data e hora.

Para **desinstalar**: remova antes a permissão de bloqueio (Ajustes do app > Permissão para bloquear a tela > Remover).

## Compilar

Requisitos: JDK 17, Android SDK (plataforma 36, build-tools), `local.properties` com `sdk.dir`.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```

## Documentação

- [docs/REQUIREMENTS.md](docs/REQUIREMENTS.md) — situação de cada requisito
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) — versões, pacotes, decisões e fluxos
- [docs/DATABASE.md](docs/DATABASE.md) — esquema SQLite, regras de histórico, migrações, backup
- [docs/NOTIFICATIONS.md](docs/NOTIFICATIONS.md) — alarmes, regras de aviso, ações, limitações
- [docs/SCREEN_SCHEDULE.md](docs/SCREEN_SCHEDULE.md) — modo painel e Device Admin
- [docs/TEST_PLAN.md](docs/TEST_PLAN.md) — testes executados no Moto G físico e resultados

## Dispositivo de referência (lido por ADB)

| Propriedade | Valor |
|---|---|
| Modelo | XT1033 (`falcon_umtsds`), build LPBS23.13-56-2 |
| Android / API | 5.1 / 22 |
| Tela | 720 × 1280 px, 320 dpi → 360 × 640 dp (área do app 360 × 592 dp em retrato) |
| RAM | ~890 MB (heap por app: 96 MB) |
| Fuso | America/Buenos_Aires, automático desligado (ver acima) |
