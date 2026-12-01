package br.com.cafeanalise.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import br.com.cafeanalise.BuildConfig
import br.com.cafeanalise.data.AppVersion
import br.com.cafeanalise.update.Updater

/** Estado do atualizador; ao voltar das configurações (permissão liberada), continua sozinho. */
@Composable
fun rememberUpdaterEstado(): Updater.Estado {
    val ctx = LocalContext.current
    val estado by Updater.estado.collectAsState()
    LifecycleResumeEffect(Unit) {
        Updater.aoVoltar(ctx)
        onPauseOrDispose { }
    }
    return estado
}

private val Updater.Estado.ocupado get() = this is Updater.Estado.Baixando || this is Updater.Estado.Instalando

/** Andamento da atualização: barra de download, aviso de permissão ou erro. */
@Composable
fun UpdateStatus(estado: Updater.Estado, url: String) {
    val uri = LocalUriHandler.current
    when (estado) {
        is Updater.Estado.Baixando -> Column(Modifier.padding(top = 12.dp)) {
            val p = estado.progresso
            if (p != null) LinearProgressIndicator(progress = { p }, color = Gold, trackColor = CardBorder, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(color = Gold, trackColor = CardBorder, modifier = Modifier.fillMaxWidth())
            Text(
                "Baixando a versão nova…" + (p?.let { " ${(it * 100).toInt()}%" } ?: ""),
                fontSize = 13.sp, color = TextMain, modifier = Modifier.padding(top = 6.dp),
            )
        }
        Updater.Estado.Instalando -> Text(
            "Pronto! Na tela do Android, toque em Atualizar.",
            fontSize = 14.sp, color = Gold, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp),
        )
        is Updater.Estado.PrecisaPermissao -> Text(
            "Só na primeira vez: na tela que abriu, ative \"Permitir desta fonte\" e volte para o app. A atualização continua sozinha.",
            fontSize = 14.sp, color = Gold, modifier = Modifier.padding(top = 12.dp),
        )
        is Updater.Estado.Erro -> Column(Modifier.padding(top = 12.dp)) {
            Text(estado.mensagem, fontSize = 14.sp, color = Down)
            TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("Baixar pelo navegador", color = Muted) }
        }
        Updater.Estado.Parado -> Unit
    }
}

/**
 * Janela de atualização: mostra a versão nova, as novidades e as correções.
 * "Atualizar agora" baixa o APK dentro do app e abre o instalador do Android (só falta tocar em Atualizar).
 * "Depois" fecha a janela até a próxima abertura do app (o cartão na tela inicial continua visível).
 */
@Composable
fun UpdateDialog(v: AppVersion, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val estado = rememberUpdaterEstado()
    AlertDialog(
        onDismissRequest = { if (!estado.ocupado) { Updater.limpar(); onDismiss() } },
        containerColor = CardBg,
        titleContentColor = Gold,
        textContentColor = TextMain,
        title = {
            Column {
                Text("Atualização disponível", fontWeight = FontWeight.Bold)
                Text(
                    "Versão ${v.name} · você tem a ${BuildConfig.VERSION_NAME}",
                    fontSize = 13.sp, color = Muted, fontWeight = FontWeight.Normal,
                )
            }
        },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (v.novidades.isNotEmpty()) {
                    Text("Novidades", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    v.novidades.forEach { Text("• $it", fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
                }
                if (v.correcoes.isNotEmpty()) {
                    Text(
                        "Correções", color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                        modifier = Modifier.padding(top = if (v.novidades.isNotEmpty()) 12.dp else 0.dp),
                    )
                    v.correcoes.forEach { Text("• $it", fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
                }
                if (v.novidades.isEmpty() && v.correcoes.isEmpty() && v.notas.isNotBlank()) {
                    Text(v.notas, fontSize = 14.sp)
                }
                if (estado == Updater.Estado.Parado) Text(
                    "Toque em Atualizar agora e depois em Atualizar na tela do Android. Seus dados e configurações continuam.",
                    fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 12.dp),
                )
                UpdateStatus(estado, v.url)
            }
        },
        confirmButton = {
            Button(
                onClick = { Updater.iniciar(ctx, v.url) },
                enabled = !estado.ocupado,
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
            ) { Text(if (estado is Updater.Estado.Erro) "Tentar de novo" else "Atualizar agora", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            if (!estado.ocupado) TextButton(onClick = { Updater.limpar(); onDismiss() }) { Text("Depois", color = Muted) }
        },
    )
}
