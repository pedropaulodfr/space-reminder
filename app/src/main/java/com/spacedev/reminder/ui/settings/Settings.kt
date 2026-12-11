package com.spacedev.reminder.ui.settings

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.spacedev.reminder.BuildConfig
import com.spacedev.reminder.R
import com.spacedev.reminder.data.models.AppSettings
import com.spacedev.reminder.data.repositories.Backup
import com.spacedev.reminder.data.repositories.Backup.InvalidBackup
import com.spacedev.reminder.services.NotificationEngine
import com.spacedev.reminder.services.ScreenSchedule
import com.spacedev.reminder.utils.Clock

class SettingsActivity : com.spacedev.reminder.ui.Screen() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        header("Ajustes")
        setupNav(R.id.navSettings)
    }

    private fun save(s: AppSettings, recreateUi: Boolean = false) {
        repo.saveSettings(s)
        NotificationEngine.reconcile(this, "settings")
        ScreenSchedule.reschedule(this)
        if (recreateUi) recreate() else refresh()
    }

    override fun refresh() {
        content.removeAllViews()
        val s = repo.settings()

        section("Aparência")
        label("Tema", 4f)
        chips(listOf("Escuro", "Claro"), if (s.theme == AppSettings.THEME_LIGHT) 1 else 0) {
            save(s.copy(theme = if (it == 1) AppSettings.THEME_LIGHT else AppSettings.THEME_DARK), recreateUi = true)
        }
        label("Orientação")
        val orients = listOf(AppSettings.ORIENT_AUTO, AppSettings.ORIENT_PORTRAIT, AppSettings.ORIENT_LANDSCAPE)
        chips(listOf("Automática", "Vertical", "Horizontal"), orients.indexOf(s.orientation).coerceAtLeast(0)) {
            save(s.copy(orientation = orients[it]), recreateUi = true)
        }

        section("Notificações")
        valueRow("Horário dos avisos", hhmm(s.notifyMinutes)) { pickTime(s.notifyMinutes) { m -> save(s.copy(notifyMinutes = m)) } }
        valueRow("Horário dos atrasados", hhmm(s.overdueMinutes)) { pickTime(s.overdueMinutes) { m -> save(s.copy(overdueMinutes = m)) } }
        valueRow("Antecedência padrão", days(s.defaultAdvanceDays)) {
            val opts = intArrayOf(0, 1, 2, 3, 5, 7)
            AlertDialog.Builder(this).setTitle("Antecedência padrão")
                .setItems(opts.map(::days).toTypedArray()) { _, i -> save(s.copy(defaultAdvanceDays = opts[i])) }.show()
        }
        valueRow("\"Mais tarde\" adia por", minutes(s.snoozeMinutes)) {
            val opts = intArrayOf(15, 30, 60, 120, 180)
            AlertDialog.Builder(this).setTitle("Adiar por")
                .setItems(opts.map(::minutes).toTypedArray()) { _, i -> save(s.copy(snoozeMinutes = opts[i])) }.show()
        }
        note("Os avisos funcionam com o app fechado e a tela desligada. Atrasados repetem todo dia até o pagamento.")

        section("Modo painel")
        switchRow("Programar a tela", "Liga e desliga sozinha todos os dias", s.panelEnabled) { save(s.copy(panelEnabled = it)) }
        valueRow("Ligar às", hhmm(s.screenOnMinutes)) { pickTime(s.screenOnMinutes) { m -> save(s.copy(screenOnMinutes = m)) } }
        valueRow("Desligar às", hhmm(s.screenOffMinutes)) { pickTime(s.screenOffMinutes) { m -> save(s.copy(screenOffMinutes = m)) } }
        val admin = ScreenSchedule.isAdminActive(this)
        valueRow("Permissão para bloquear a tela", if (admin) "Ativa" else "Ativar") {
            if (admin) {
                AlertDialog.Builder(this).setTitle("Remover permissão?")
                    .setMessage("Sem ela o app não consegue desligar a tela no horário. Também é preciso removê-la antes de desinstalar o app.")
                    .setNegativeButton("Manter", null)
                    .setPositiveButton("Remover") { _, _ ->
                        (getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager).removeActiveAdmin(ScreenSchedule.adminComponent(this))
                        content.postDelayed({ refresh() }, 500)
                    }.show()
            } else {
                startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ScreenSchedule.adminComponent(this))
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Usada só para desligar (bloquear) a tela no horário programado do modo painel."))
            }
        }
        note(if (admin) "Fora do horário a tela segue o tempo limite do Android. Sugestão: deixe em 1 minuto em Configurações > Tela."
             else "Sem essa permissão a tela só apaga pelo tempo limite do Android.")

        section("Backup")
        button("Exportar backup (JSON)", 1) {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "space-reminder-${Clock.today().iso()}.json"), REQ_EXPORT)
        }
        button("Restaurar backup", 1) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT)
        }
        note("A restauração substitui todos os dados atuais pelos do arquivo.")

        section("Sobre")
        note("Space Reminder ${BuildConfig.VERSION_NAME} · funciona offline, sem conta e sem internet.")
    }

    @Deprecated("Activity result API needs extra dependencies; this is fine on API 22")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) return
        try {
            when (requestCode) {
                REQ_EXPORT -> {
                    contentResolver.openOutputStream(uri)!!.use { it.write(Backup.export(repo.db).toByteArray()) }
                    toast("Backup salvo.")
                }
                REQ_IMPORT -> {
                    val json = contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                    val summary = Backup.validate(json)
                    AlertDialog.Builder(this).setTitle("Restaurar este backup?")
                        .setMessage("$summary.\n\nTodos os dados atuais serão substituídos.")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Restaurar") { _, _ ->
                            try {
                                Backup.restore(repo.db, json)
                                repo.invalidateSettings()
                                repo.ensureOccurrences()
                                NotificationEngine.reconcile(this, "restore")
                                ScreenSchedule.reschedule(this)
                                toast("Backup restaurado.")
                                recreate()
                            } catch (e: InvalidBackup) { error(e.message) }
                        }.show()
                }
            }
        } catch (e: InvalidBackup) { error(e.message) }
        catch (e: Exception) { error("Não foi possível ler ou gravar o arquivo: ${e.message}") }
    }

    private fun error(msg: String?) = AlertDialog.Builder(this).setTitle("Backup").setMessage(msg).setPositiveButton("OK", null).show()
    private fun toast(msg: String) = Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    private fun days(n: Int) = when (n) { 0 -> "Só no dia"; 1 -> "1 dia"; else -> "$n dias" }
    private fun minutes(n: Int) = if (n < 60) "$n min" else if (n % 60 == 0) "${n / 60} h" else "${n / 60} h ${n % 60}"

    companion object { const val REQ_EXPORT = 11; const val REQ_IMPORT = 12 }
}
