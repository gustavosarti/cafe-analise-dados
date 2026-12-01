package br.com.cafeanalise.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import br.com.cafeanalise.UiState
import br.com.cafeanalise.data.CccvQuote
import br.com.cafeanalise.data.FxRate
import br.com.cafeanalise.data.Market
import br.com.cafeanalise.data.Quote
import br.com.cafeanalise.data.Settings
import br.com.cafeanalise.util.BR
import br.com.cafeanalise.util.brl
import br.com.cafeanalise.util.fmt
import br.com.cafeanalise.util.label
import br.com.cafeanalise.util.pct
import br.com.cafeanalise.analysis.Analytics
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun HomeScreen(state: UiState, settings: Settings, onOpenBoletim: () -> Unit = {}) {
    val fx = state.fx?.getOrNull()
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 2.dp)) {
                val today = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", BR))
                Text(today.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    state.updatedAt?.let { "Atualizado às " + it.format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " · atualiza sozinho a cada minuto" } ?: "Carregando…",
                    fontSize = 13.sp, color = Muted,
                )
            }
        }

        // ---------------- Aviso de versão nova (build automático do GitHub)
        state.novaVersao?.let { v -> item { UpdateCard(v) } }

        // ---------------- Cotação CCCV (Vitória/ES): conilon, arábica rio e arábica dura
        item { CccvTiles(state) }

        // ---------------- Bolsas: robusta Londres, arábica NY e dólar
        item { BolsaTiles(state) }

        // ---------------- O que o mercado espera (agente de IA + mercado futuro)
        item { ConilonSummary(state, settings) }

        // ---------------- Boletim do dia (agente)
        state.boletim?.getOrNull()?.takeIf { it.disponivel }?.let { b ->
            item { BoletimCard(b, onOpenBoletim) }
        }

        item { Disclaimer("Bolsas com atraso de ~15 min. CCCV: preço do físico em Vitória/ES. Informação de apoio, não é recomendação.") }
    }
}

@Composable
private fun CardLabel(text: String, sub: String? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, fontSize = 12.sp, color = Gold, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
        if (sub != null) Text(sub, fontSize = 12.sp, color = Muted)
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(Modifier.padding(vertical = 2.dp), color = CardBorder)

/** Linha padrão: nome à esquerda, valor + variação à direita. */
@Composable
private fun PriceRow(
    title: String,
    subtitle: String?,
    value: String,
    unit: String?,
    changePct: Double?,
    subtitleColor: androidx.compose.ui.graphics.Color = Muted,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = subtitleColor)
        }
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (unit != null) Text(" $unit", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(bottom = 2.dp))
            }
            if (changePct != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    (if (changePct > 0) "▲ " else if (changePct < 0) "▼ " else "") + changePct.pct(),
                    fontSize = 13.sp, color = changeColor(changePct), fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun MarketRow(m: Market, name: String, place: String, res: Result<Quote>?, fx: FxRate?, settings: Settings) {
    val q = res?.getOrNull()
    when {
        res == null -> PriceRow(name, place, "…", null, null)
        q == null -> PriceRow(name, "$place · indisponível", "—", null, null, Down)
        else -> {
            val brlBag = fx?.let { m.usdPerBag(q.price) * it.bid + settings.basis(m) }
            PriceRow(
                title = "$name · $place",
                subtitle = brlBag?.let { brl(it) + "/saca" },
                value = q.price.fmt(m.decimals),
                unit = m.unit,
                changePct = q.changePct,
            )
        }
    }
}

@Composable
private fun FxRow(res: Result<FxRate>?) {
    val fx = res?.getOrNull()
    when {
        res == null -> PriceRow("Dólar", "comercial", "…", null, null)
        fx == null -> PriceRow("Dólar", "indisponível", "—", null, null, Down)
        else -> PriceRow("Dólar", "comercial", "R$ " + fx.bid.fmt(4), null, fx.changePct)
    }
}

@Composable
private fun CccvCard(res: Result<CccvQuote>?, state: UiState, fx: FxRate?) {
    val c = res?.getOrNull()
    val last = c?.last
    val prev = c?.previous
    SectionCard {
        CardLabel(
            "ESPÍRITO SANTO · CCCV",
            if (c != null && last != null) c.lastLabel else null,
        )
        when {
            res == null -> Text("Carregando…", color = Muted, modifier = Modifier.padding(vertical = 8.dp))
            c == null || last == null -> {
                Text("Não foi possível carregar a cotação do CCCV.", color = Down, modifier = Modifier.padding(top = 6.dp))
                Text(res?.exceptionOrNull()?.message ?: "", fontSize = 12.sp, color = Muted)
            }
            else -> {
                // Equivalente da bolsa em R$/saca (sem diferencial) para comparar com o físico.
                fun bolsa(m: Market): Double? {
                    val q = state.quote(m) ?: return null
                    val rate = fx?.bid ?: return null
                    return m.usdPerBag(q.price) * rate
                }
                CccvRow("Arábica dura", last.dura, prev?.dura, bolsa(Market.ARABICA), "NY")
                RowDivider()
                CccvRow("Arábica rio", last.rio, prev?.rio, bolsa(Market.ARABICA), "NY")
                RowDivider()
                CccvRow("Conilon 7/8", last.conilon, prev?.conilon, bolsa(Market.ROBUSTA), "Londres")
                val avg = listOfNotNull(
                    c.avgDura?.let { "dura ${it.fmt(0)}" },
                    c.avgRio?.let { "rio ${it.fmt(0)}" },
                    c.avgConilon?.let { "conilon ${it.fmt(0)}" },
                )
                if (avg.isNotEmpty() && c.days.isNotEmpty()) {
                    Text(
                        "Média de ${c.monthName.lowercase(BR)}: " + avg.joinToString(" · "),
                        fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CccvRow(name: String, price: Double?, previous: Double?, bolsa: Double?, bolsaName: String) {
    if (price == null) {
        PriceRow(name, "sem cotação no dia", "—", null, null)
        return
    }
    val chg = previous?.takeIf { it != 0.0 }?.let { (price / it - 1) * 100 }
    val diff = bolsa?.let { price - it }
    PriceRow(
        title = name,
        subtitle = diff?.let { "vs. $bolsaName: " + (if (it >= 0) "+" else "−") + brl(kotlin.math.abs(it)) },
        value = brl(price),
        unit = null,
        changePct = chg,
    )
}

/**
 * Resumo em linguagem simples: preço do conilon no CCCV, se subiu ou caiu, quanto valem as sacas
 * e para onde o mercado futuro de Londres aponta.
 */
@Composable
private fun ConilonSummary(state: UiState, settings: Settings) {
    val c = state.cccv?.getOrNull()
    val last = c?.last
    val price = last?.conilon
    val prev = c?.previous?.conilon
    SectionCard {
        CardLabel("O QUE O MERCADO ESPERA", "conilon")
        if (price == null) {
            Text(if (state.cccv == null) "Carregando…" else "Preço do conilon indisponível no momento.", color = Muted)
            return@SectionCard
        }
        val sacas = settings.sacas
        if (sacas > 0) {
            Row(
                Modifier.fillMaxWidth().background(Gold.copy(alpha = 0.10f), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Suas ${sacas.fmt(if (sacas % 1.0 == 0.0) 0 else 1)} sacas hoje",
                    fontSize = 14.sp, color = TextMain, modifier = Modifier.weight(1f),
                )
                Text(brl(price * sacas), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Gold)
            }
        }

        // "O que o mercado espera": escrito pelo agente (mundo + Espírito Santo) quando houver boletim;
        // senão, texto automático a partir da curva de Londres.
        val tvf = todayVsFuture(state, Market.ROBUSTA)
        val bol = state.boletim?.getOrNull()?.takeIf { it.disponivel && it.temExpectativa }
        if (bol != null) {
            ExpectativaBloco("MUNDO", bol.mundoTendencia, bol.mundoTexto)
            ExpectativaBloco("ESPÍRITO SANTO", bol.esTendencia, bol.esTexto)
            if (tvf != null && tvf.points.isNotEmpty() && tvf.inCccv) {
                val min = tvf.points.minOf { it.second }
                val max = tvf.points.maxOf { it.second }
                Text(
                    "Mercado futuro de Londres até ${tvf.points.last().first.expiry.label()}: conilon entre ${brl(min)} e ${brl(max)} a saca. " +
                        "Análise de IA (${boletimDataLabel(bol).lowercase()}), não é garantia.",
                    fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 8.dp),
                )
            }
        } else if (tvf != null && tvf.points.isNotEmpty()) {
            val (_, b) = readingVsToday(tvf)
            val (icon, word, color) = when {
                b < 0 -> Triple("▼", "MENOR que hoje", Down)
                b > 0 -> Triple("▲", "MAIOR que hoje", Up)
                else -> Triple("▶", "parecido com hoje", Muted)
            }
            val min = tvf.points.minOf { it.second }
            val max = tvf.points.maxOf { it.second }
            Text("$icon Preço futuro $word", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.padding(top = 10.dp))
            Text(
                "Nos próximos meses (até ${tvf.points.last().first.expiry.label()}), o mercado de Londres indica " +
                    (if (tvf.inCccv) "o conilon entre ${brl(min)} e ${brl(max)} a saca" else "a robusta entre ${min.fmt(0)} e ${max.fmt(0)} US$/t") +
                    ". É uma estimativa do mercado, não uma garantia.",
                fontSize = 13.sp, color = Muted, modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** Um bloco da expectativa escrita pelo agente: rótulo, seta de tendência e texto. */
@Composable
fun ExpectativaBloco(rotulo: String, tendencia: String, texto: String) {
    if (texto.isBlank()) return
    val (icon, word, color) = when (tendencia.trim().lowercase()) {
        "alta" -> Triple("▲", "tendência de alta", Up)
        "queda" -> Triple("▼", "tendência de queda", Down)
        "estavel", "estável" -> Triple("▶", "tendência estável", Muted)
        else -> Triple("", "", Muted)
    }
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(rotulo, fontSize = 12.sp, color = Gold, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            if (word.isNotBlank()) Text("  $icon $word", fontSize = 14.sp, color = color, fontWeight = FontWeight.Bold)
        }
        Text(texto, fontSize = 14.sp, color = TextMain, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Cartão "Nova versão disponível": abre o download do APK no navegador para instalar por cima. */
@Composable
private fun UpdateCard(v: br.com.cafeanalise.data.AppVersion) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    SectionCard {
        CardLabel("NOVA VERSÃO DISPONÍVEL", "v${v.name}")
        val itens = v.novidades + v.correcoes
        if (itens.isNotEmpty()) itens.take(3).forEach { Text("• $it", fontSize = 14.sp, color = TextMain) }
        else if (v.notas.isNotBlank()) Text(v.notas, fontSize = 14.sp, color = TextMain)
        androidx.compose.material3.Button(
            onClick = { runCatching { uri.openUri(v.url) } },
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Gold, contentColor = androidx.compose.ui.graphics.Color.Black),
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) { Text("Baixar e instalar", fontWeight = FontWeight.Bold) }
        Text(
            "Abra o arquivo baixado e toque em Atualizar. Seus dados e configurações continuam.",
            fontSize = 12.sp, color = Muted, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// ======================================================================= tabelas de cotação

/** Um quadro da tabela: nome, valor, unidade e variação do dia. */
private data class Tile(
    val label: String,
    val value: String?,
    val unit: String?,
    val changePct: Double?,
    val destaque: Boolean = false,
)

/** Linha de 3 quadros lado a lado, no estilo de cotação (como no desenho). */
@Composable
private fun TilesCard(titulo: String, sub: String?, tiles: List<Tile>, erro: String? = null) {
    SectionCard {
        CardLabel(titulo, sub)
        if (erro != null) {
            Text(erro, color = Down, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            return@SectionCard
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.forEach { t -> PriceTile(t, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun PriceTile(t: Tile, modifier: Modifier) {
    val bg = if (t.destaque) Gold.copy(alpha = 0.10f) else androidx.compose.ui.graphics.Color(0xFF231F1B)
    val border = if (t.destaque) Gold.copy(alpha = 0.55f) else CardBorder
    Column(
        modifier
            .background(bg, RoundedCornerShape(14.dp))
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            t.label, fontSize = 12.sp, color = if (t.destaque) Gold else Muted, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        val v = t.value ?: "—"
        Text(
            v, fontSize = if (v.length > 8) 16.sp else 19.sp, fontWeight = FontWeight.Bold,
            color = if (t.destaque) Gold else TextMain, maxLines = 1, modifier = Modifier.padding(top = 6.dp),
        )
        if (t.unit != null) Text(t.unit, fontSize = 10.sp, color = Muted, maxLines = 1)
        val p = t.changePct
        Box(
            Modifier
                .padding(top = 8.dp)
                .background(changeColor(p).copy(alpha = 0.14f), RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                when {
                    p == null -> "—"
                    kotlin.math.abs(p) < 0.05 -> "0,0%"
                    p > 0 -> "▲ " + p.fmt(1) + "%"
                    else -> "▼ " + (-p).fmt(1) + "%"
                },
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = changeColor(p), maxLines = 1,
            )
        }
    }
}

/** Cotação CCCV: conilon (destaque), arábica rio e arábica dura, com a variação desde o dia anterior. */
@Composable
private fun CccvTiles(state: UiState) {
    val res = state.cccv
    val c = res?.getOrNull()
    val last = c?.last
    val prev = c?.previous
    fun pct(a: Double?, b: Double?) = if (a != null && b != null && b != 0.0) (a / b - 1) * 100 else null
    TilesCard(
        titulo = "COTAÇÃO CCCV",
        sub = if (c != null && last != null) "${c.lastLabel} · R$/saca" else "R$/saca",
        tiles = listOf(
            Tile("Conilon", last?.conilon?.fmt(2), null, pct(last?.conilon, prev?.conilon), destaque = true),
            Tile("Arábica rio", last?.rio?.fmt(2), null, pct(last?.rio, prev?.rio)),
            Tile("Arábica dura", last?.dura?.fmt(2), null, pct(last?.dura, prev?.dura)),
        ),
        erro = when {
            res == null -> null
            c == null || last == null -> "Não foi possível carregar a cotação do CCCV agora. Toque em atualizar."
            else -> null
        },
    )
}

/** Bolsas de referência: robusta (Londres), arábica (Nova York) e dólar. */
@Composable
private fun BolsaTiles(state: UiState) {
    val rob = state.quote(Market.ROBUSTA)
    val ara = state.quote(Market.ARABICA)
    val fx = state.fx?.getOrNull()
    TilesCard(
        titulo = "BOLSAS",
        sub = "atraso de ~15 min",
        tiles = listOf(
            Tile("Robusta Londres", rob?.price?.fmt(0), "US$/t", rob?.changePct),
            Tile("Arábica NY", ara?.price?.fmt(2), "US¢/lb", ara?.changePct),
            Tile("Dólar", fx?.bid?.fmt(4), "R$", fx?.changePct),
        ),
    )
}
