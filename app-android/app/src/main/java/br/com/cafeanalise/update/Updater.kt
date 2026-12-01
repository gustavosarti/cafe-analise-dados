package br.com.cafeanalise.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualizador dentro do app: baixa o APK novo do GitHub e entrega para o instalador do Android.
 * O usuário só confirma "Atualizar" na tela do sistema (o Android não permite instalar em silêncio).
 * Na primeira vez, o Android pede para permitir que o Café Análise instale apps.
 */
object Updater {
    sealed interface Estado {
        data object Parado : Estado
        /** Esperando o usuário liberar "instalar apps desta fonte" nas configurações. */
        data class PrecisaPermissao(val url: String) : Estado
        data class Baixando(val progresso: Float?) : Estado
        data object Instalando : Estado
        data class Erro(val mensagem: String) : Estado
    }

    private val _estado = MutableStateFlow<Estado>(Estado.Parado)
    val estado: StateFlow<Estado> = _estado
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val ACAO = "br.com.cafeanalise.INSTALL_STATUS"

    fun podeInstalar(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ctx.packageManager.canRequestPackageInstalls()

    /** Toque em "Atualizar agora". */
    fun iniciar(ctx: Context, url: String) {
        val e = _estado.value
        if (e is Estado.Baixando || e is Estado.Instalando) return
        val app = ctx.applicationContext
        if (!podeInstalar(app)) {
            _estado.value = Estado.PrecisaPermissao(url)
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        _estado.value = Estado.Baixando(null)
        scope.launch {
            try {
                val apk = baixar(app, url)
                _estado.value = Estado.Instalando
                instalar(app, apk)
            } catch (t: Throwable) {
                _estado.value = Estado.Erro("Não foi possível baixar a atualização. Verifique a internet e tente de novo.")
            }
        }
    }

    /** Chamado quando o app volta das configurações: se a permissão foi dada, continua sozinho. */
    fun aoVoltar(ctx: Context) {
        val e = _estado.value
        if (e is Estado.PrecisaPermissao && podeInstalar(ctx)) {
            _estado.value = Estado.Parado
            iniciar(ctx, e.url)
        }
    }

    fun limpar() {
        val e = _estado.value
        if (e is Estado.Erro || e is Estado.PrecisaPermissao) _estado.value = Estado.Parado
    }

    private fun baixar(ctx: Context, url: String): File {
        val dir = File(ctx.cacheDir, "atualizacao").apply { mkdirs() }
        val destino = File(dir, "CafeAnalise.apk")
        var atual = URL(url)
        var con: HttpURLConnection
        var saltos = 0
        // Segue os redirecionamentos do GitHub (github.com → objects.githubusercontent.com).
        while (true) {
            con = (atual.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "CafeAnalise")
            }
            val code = con.responseCode
            if (code in 300..399 && saltos < 8) {
                val loc = con.getHeaderField("Location") ?: error("redirecionamento sem destino")
                con.disconnect()
                atual = URL(atual, loc)
                saltos++
                continue
            }
            if (code != 200) error("HTTP $code")
            break
        }
        val total = con.contentLengthLong
        con.inputStream.use { inp ->
            destino.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var lido = 0L
                var ultimo = -1
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    lido += n
                    if (total > 0) {
                        val pct = (lido * 100 / total).toInt()
                        if (pct != ultimo) { ultimo = pct; _estado.value = Estado.Baixando(lido.toFloat() / total) }
                    }
                }
            }
        }
        con.disconnect()
        if (destino.length() < 100_000) error("arquivo incompleto")
        return destino
    }

    private fun instalar(ctx: Context, apk: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            // Android 12+: quando o sistema permite, atualiza sem pedir confirmação.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            apk.inputStream().use { inp ->
                s.openWrite("CafeAnalise.apk", 0, apk.length()).use { out ->
                    inp.copyTo(out)
                    s.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val intent = Intent(ctx, StatusReceiver::class.java).setAction(ACAO)
            val pending = PendingIntent.getBroadcast(ctx, id, intent, flags)
            s.commit(pending.intentSender)
        }
    }

    internal fun falhou(msg: String) { _estado.value = Estado.Erro(msg) }
    internal fun cancelado() { _estado.value = Estado.Parado }
}

/** Recebe o andamento da instalação: abre a tela de confirmação do Android ou mostra o erro. */
class StatusReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmar = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirmar != null) {
                    confirmar.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { ctx.startActivity(confirmar) }.onFailure { Updater.falhou("Não foi possível abrir o instalador do Android.") }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.cancelado() // o app é reiniciado pelo sistema
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.cancelado()
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Updater.falhou("Esta versão não pode ser instalada por cima da atual (assinatura diferente). Desinstale o app e instale pelo site.")
            PackageInstaller.STATUS_FAILURE_STORAGE -> Updater.falhou("Sem espaço no celular para instalar a atualização.")
            else -> Updater.falhou(
                "A instalação não foi concluída" +
                    (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { ": $it" } ?: ".")
            )
        }
    }
}
