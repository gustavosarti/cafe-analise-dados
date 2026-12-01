package br.com.cafeanalise.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.cafeanalise.BuildConfig
import br.com.cafeanalise.data.AppVersion

/**
 * Janela de atualização: mostra a versão nova, as novidades e as correções, e abre o download do APK.
 * "Depois" fecha a janela até a próxima abertura do app (o cartão na tela inicial continua visível).
 */
@Composable
fun UpdateDialog(v: AppVersion, onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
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
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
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
                Text(
                    "Depois de baixar, abra o arquivo e toque em Atualizar. Seus dados e configurações continuam.",
                    fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { runCatching { uri.openUri(v.url) }; onDismiss() },
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color.Black),
            ) { Text("Atualizar agora", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Depois", color = Muted) }
        },
    )
}
