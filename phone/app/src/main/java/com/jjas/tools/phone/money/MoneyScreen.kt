@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.jjas.tools.phone.money

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jjas.tools.phone.brief.BriefText
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.Icons
import com.jjas.tools.phone.ui.M3Shapes
import com.jjas.tools.phone.ui.OnPastel
import com.jjas.tools.phone.ui.ShapeIcon
import com.jjas.tools.phone.ui.Glyph
import com.jjas.tools.phone.brief.P
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

private val ES = Locale("es", "MX")
private fun m(c: Long) = BriefText.money(c)

/** Everything the screen shows, read once per change. */
private data class MoneyState(
    val accounts: List<Account> = emptyList(), val categories: List<Category> = emptyList(), val txs: List<Tx> = emptyList(),
    val bal: Map<String, Long> = emptyMap(), val loaded: Boolean = false,
    val pending: List<Pending> = emptyList(),
)

/** What the screen showed last: going back to the tab shows it at once while it reads again. */
@Volatile private var lastState: MoneyState? = null

/** «Open the night review» from the notification. */
object MoneyNav { val review = kotlinx.coroutines.flow.MutableStateFlow(false) }

@Composable
fun MoneyScreen() {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var st by remember { mutableStateOf(lastState ?: MoneyState()) }
    LaunchedEffect(version) {
        st = withContext(Dispatchers.IO) {
            val db = MoneyDb.get(ctx)
            val acc = db.accounts(); val txs = db.txs()
            MoneyState(acc, db.categories(), txs, balances(acc, txs), true, db.pending().map { MoneyDb.suggest(ctx, it, acc) })
        }
        lastState = st
    }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var editCat by remember { mutableStateOf<Category?>(null) }
    var newCat by remember { mutableStateOf(false) }
    var editAcc by remember { mutableStateOf<Account?>(null) }
    val wantReview by MoneyNav.review.collectAsState()
    var reviewing by remember { mutableStateOf(false) }
    LaunchedEffect(wantReview, st.loaded) { if (wantReview && st.loaded) { reviewing = st.pending.isNotEmpty(); MoneyNav.review.value = false } }
    var newAcc by remember { mutableStateOf(false) }
    var editTx by remember { mutableStateOf<Tx?>(null) }
    var shown by remember { mutableIntStateOf(400) }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    // Writes and the summary off the screen's thread (≈6,000 movements), then read again
    fun reload() {
        com.jjas.tools.phone.brief.Brief.invalidate()
        scope.launch { withContext(Dispatchers.IO) { MoneyDb.refresh(ctx); com.jjas.tools.phone.brief.HoyWidget.update(ctx) }; version++ }
    }
    val catById = remember(st) { st.categories.associateBy { it.id } }
    val accById = remember(st) { st.accounts.associateBy { it.id } }
    val today = LocalDate.now()
    val month = today.toString().take(7)
    val monthTx = remember(st) { st.txs.filter { it.date.startsWith(month) } }

    Box(Modifier.fillMaxSize().background(P.bg)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 190.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column {
                    Text(today.month.getDisplayName(TextStyle.FULL, ES).replaceFirstChar { it.uppercase() }, color = P.dim, fontSize = 13.sp)
                    Text("Dinero", color = P.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (st.loaded && st.txs.isEmpty() && st.accounts.isEmpty()) item { ImportCard { version++ } }
            if (st.pending.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.agendaBg).clickable { reviewing = true }.padding(15.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ShapeIcon(Icons.Rounded.NotificationsActive, M3Shapes.Sunny, P.peach, P.onPeach, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${st.pending.size} ${if (st.pending.size == 1) "movimiento" else "movimientos"} por revisar", color = P.agendaFg, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("De los avisos del banco", color = P.agendaFg, fontSize = 12.sp)
                    }
                    Text("Revisar", color = P.onPeach, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(P.peach).padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            item {
                val total = st.accounts.filter { it.inTotal && !it.archived }.sumOf { st.bal[it.id] ?: 0 }
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(P.heroA, P.heroB))).padding(16.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Disponible", color = P.dim, fontSize = 12.sp)
                                Text((if (total < 0) "−" else "") + m(Math.abs(total)), color = P.text, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                            }
                            ShapeIcon(Icons.Rounded.AccountBalanceWallet, M3Shapes.Cookie12, P.violet, P.onViolet, 48.dp)
                        }
                        // Balance general: every account, like Gestor de gastos shows it under the total
                        val all = st.accounts.sumOf { st.bal[it.id] ?: 0 }
                        val inN = st.accounts.count { !it.archived && it.inTotal }
                        Text("Balance general: " + (if (all < 0) "−" else "") + m(Math.abs(all)) + " · disponible es ${if (inN == 1) "1 cuenta" else "$inN cuentas"} (ojo abierto)",
                            color = P.dim, fontSize = 12.sp)
                        Row(Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Ingresos del mes", color = P.dim, fontSize = 12.sp)
                                Text("+" + m(monthTx.filter { it.type == "in" && Logic.counts(it) }.sumOf { it.amount }), color = P.green, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Gastos del mes", color = P.dim, fontSize = 12.sp)
                                Text("−" + m(monthTx.filter { it.type == "out" && Logic.counts(it) }.sumOf { it.amount }), color = P.red, fontWeight = FontWeight.Bold)
                            }
                        }
                        // What was left out (no category: adjustments), so it doesn't look lost
                        val loose = monthTx.filter { it.type != "move" && it.category == null }
                        if (loose.isNotEmpty()) Text("Sin categoría (no cuentan): +" + m(loose.filter { it.type == "in" }.sumOf { it.amount }) +
                            " / −" + m(loose.filter { it.type == "out" }.sumOf { it.amount }) + " · búscalos con «sin categoría»",
                            color = P.dim, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Movimientos", "Cuentas", "Categorías", "Gráficas").forEachIndexed { i, s -> Pill(s, tab == i) { tab = i } }
                }
            }
            when (tab) {
                0 -> {
                    item {
                        OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                            placeholder = { Text("Buscar: nota, categoría, cuenta, monto o 2026-11") },
                            trailingIcon = { if (query.isNotEmpty()) Text("✕", color = P.dim, modifier = Modifier.clip(CircleShape).clickable { query = "" }.padding(12.dp)) })
                    }
                    val found = if (query.isBlank()) st.txs else st.txs.filter { Logic.matches(it, query, catById[it.category]?.name ?: if (it.type != "move") "sin categoría" else null, accById[it.account]?.name, accById[it.toAccount]?.name) }
                    if (query.isNotBlank()) item {
                        val out = found.filter { it.type == "out" }.sumOf { it.amount }; val inn = found.filter { it.type == "in" }.sumOf { it.amount }
                        Text("${found.size} movimientos · gastos −${m(out)} · ingresos +${m(inn)}", color = P.dim, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
                    }
                    val byDay = found.take(shown).groupBy { it.date }
                    byDay.forEach { (day, list) ->
                        item(key = "d$day") {
                            val net = list.sumOf { if (it.type == "in") it.amount else if (it.type == "out") -it.amount else 0 }
                            Text(dayTitle(day) + " · " + (if (net >= 0) "+" else "−") + m(Math.abs(net)), color = P.dim, fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                        }
                        item(key = "l$day") {
                            Card { Column { list.forEach { t -> TxRow(t, catById, accById) { editTx = t } } } }
                        }
                    }
                    if (found.size > shown) item {
                        Text("Ver más (llevas ${shown} de ${found.size})", color = P.violet, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(P.card).clickable { shown += 400 }.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                }
                1 -> {
                    val groups = listOf(
                        "Débito y efectivo" to st.accounts.filter { !it.archived && it.kind in setOf("debit", "cash") },
                        "Ahorro" to st.accounts.filter { !it.archived && it.kind == "savings" },
                        "Crédito" to st.accounts.filter { !it.archived && it.kind == "credit" },
                        "Archivadas" to st.accounts.filter { it.archived },
                    ).filter { it.second.isNotEmpty() }
                    groups.forEach { (title, list) ->
                        item { Text(title, color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp)) }
                        item {
                            Card {
                                Column {
                                    list.forEach { a ->
                                        val b = st.bal[a.id] ?: 0
                                        Row(Modifier.fillMaxWidth().clickable { editAcc = a }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Emoji(a.icon, Color(a.color.toInt()), M3Shapes.Clover)
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(a.name, color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                                if (!a.inTotal) Text("no cuenta en el total", color = P.dim, fontSize = 11.5.sp)
                                            }
                                            Text((if (b < 0) "−" else "") + m(Math.abs(b)), color = if (b < 0) P.red else if (a.inTotal) P.text else P.dim, fontWeight = FontWeight.Bold)
                                            // One tap: in or out of the total
                                            androidx.compose.material3.Icon(if (a.inTotal) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                                contentDescription = if (a.inTotal) "Cuenta en el total" else "No cuenta en el total", tint = if (a.inTotal) P.text else P.dim,
                                                modifier = Modifier.padding(start = 6.dp).clip(CircleShape)
                                                .clickable { MoneyDb.get(ctx).saveAccount(a.copy(inTotal = !a.inTotal)); reload() }.padding(12.dp).size(22.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("＋ Nueva cuenta", color = P.violet, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(P.card).clickable { newAcc = true }.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                }
                3 -> item { Charts(st, catById) }
                else -> {
                    listOf("out" to "Gastos", "in" to "Ingresos").forEach { (type, title) ->
                        item { Text(title, color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp)) }
                        item {
                            Card {
                                Column {
                                    st.categories.filter { it.type == type && !it.archived }.forEach { k ->
                                        val spent = monthTx.filter { it.category == k.id && it.type == type }.sumOf { it.amount }
                                        Column(Modifier.fillMaxWidth().clickable { editCat = k }.padding(vertical = 8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Emoji(k.icon, Color(k.color.toInt()))
                                                Spacer(Modifier.width(12.dp))
                                                Text(k.name, color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                                Text(m(spent) + if (k.limit > 0) " / " + m(k.limit) else "", color = P.dim, fontSize = 13.sp)
                                            }
                                            if (k.limit > 0) Bar(spent.toFloat() / k.limit, if (spent > k.limit) P.pink else Color(k.color.toInt()), Modifier.padding(top = 6.dp, start = 52.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("＋ Nueva categoría", color = P.violet, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(P.card).clickable { newCat = true }.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                    val archived = st.categories.filter { it.archived }
                    if (archived.isNotEmpty()) item {
                        Text("Archivadas: " + archived.joinToString(", ") { it.name }, color = P.dim, fontSize = 12.sp)
                    }
                }
            }
        }
        // + new movement
        // Above the bottom bar (it's drawn over this screen)
        Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 86.dp).size(62.dp).clip(RoundedCornerShape(20.dp)).background(P.violet)
            .clickable { if (st.accounts.none { !it.archived }) { tab = 1; newAcc = true } else adding = true }, contentAlignment = Alignment.Center) {
            Text("+", color = P.onViolet, fontSize = 30.sp)
        }
    }

    if (adding || editTx != null) AddTxDialog(st, editTx, onDone = { adding = false; editTx = null; reload() })
    if (reviewing) ReviewDialog(st, onDone = { reviewing = false; reload() })
    if (newAcc || editAcc != null) AccountDialog(editAcc, editAcc?.let { st.bal[it.id] }, st.accounts.size,
        onDone = { newAcc = false; editAcc = null; reload() })
    if (newCat || editCat != null) CategoryDialog(editCat, st.categories.size, onDone = { newCat = false; editCat = null; version++ })
}

private fun dayTitle(d: String): String {
    val date = runCatching { LocalDate.parse(d) }.getOrNull() ?: return d
    val today = LocalDate.now()
    return when (date) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, ES).replaceFirstChar { it.uppercase() } + " ${date.dayOfMonth} " +
            date.month.getDisplayName(TextStyle.SHORT, ES) + if (date.year != today.year) " ${date.year}" else ""
    }
}

@Composable
private fun TxRow(t: Tx, cats: Map<String, Category>, accs: Map<String, Account>, onClick: () -> Unit) {
    val k = t.category?.let { cats[it] }
    val title = when (t.type) { "move" -> "Transferencia"; else -> k?.name ?: "Sin categoría" }
    val sub = when (t.type) {
        "move" -> "${accs[t.account]?.name ?: "?"} → ${accs[t.toAccount]?.name ?: "?"}"
        else -> listOf(t.note, accs[t.account]?.name.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (t.type == "move") Emoji("🔁", P.blue, M3Shapes.Sunny) else Emoji(k?.icon ?: "💰", k?.color?.let { Color(it.toInt()) } ?: P.chipStrong)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (sub.isNotEmpty()) Text(sub, color = P.dim, fontSize = 11.5.sp, maxLines = 1)
        }
        Text(when (t.type) { "out" -> "−"; "in" -> "+"; else -> "" } + m(t.amount),
            color = when (t.type) { "out" -> P.red; "in" -> P.green; else -> P.dim }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card).padding(horizontal = 15.dp, vertical = 7.dp)) { content() }
}

@Composable
private fun Emoji(e: String, bg: Color, shape: androidx.compose.ui.graphics.Shape = M3Shapes.Cookie9) {
    // The emoji is only the key: it's drawn as a Material icon in an Expressive shape, on the item's own color
    Glyph(e, shape, bg.copy(alpha = 1f))
}

@Composable
private fun Pill(text: String, on: Boolean, click: () -> Unit) {
    Text(text, color = if (on) P.onViolet else P.dim, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) P.violet else P.chip).clickable(onClick = click)
            .padding(horizontal = 13.dp, vertical = 8.dp))
}

@Composable
private fun Bar(frac: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = .18f))) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).height(7.dp).clip(RoundedCornerShape(9.dp)).background(color))
    }
}

/** First time: bring the «Gestor de gastos» history. */
@Composable
fun ImportCard(done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sum by MoneyDb.summary.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MoneyDb.refresh(ctx) } }   // to know if there is something already
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { busy = true; scope.launch { MoneyDb.importBackup(ctx, uri); busy = false; done() } }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(P.agendaBg).padding(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Trae tu historial", color = P.agendaFg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Elige el respaldo de Gestor de gastos (.mmbackup). Se lee aquí en el cel y no sale de él. Si importas otra vez, se reemplazan los movimientos importados; lo que agregaste aquí y lo que cambiaste en cuentas y categorías se queda.",
                color = P.agendaFg, fontSize = 13.sp)
            Text(if (busy) "Importando…" else "Elegir respaldo", color = P.onPeach, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(P.peach).clickable(enabled = !busy) { if (sum.txs > 0) ask = true else pick.launch(arrayOf("*/*")) }
                    .padding(horizontal = 18.dp, vertical = 10.dp))
            if (sum.message.isNotEmpty()) Text(sum.message, color = P.agendaFg, fontSize = 13.sp)
        }
    }
    if (ask) AlertDialog(onDismissRequest = { ask = false }, title = { Text("¿Importar otra vez?") },
        text = { Text("Ya tienes ${sum.txs} movimientos. Los que vinieron del respaldo se cambian por los del nuevo; si anotaste aquí algo que también está en el respaldo, saldrá dos veces.") },
        confirmButton = { TextButton(onClick = { ask = false; pick.launch(arrayOf("*/*")) }) { Text("Elegir respaldo") } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancelar") } })
}

private val EMOJIS = listOf("🍔", "☕", "🛒", "🍎", "🚇", "🚕", "🚲", "🚗", "🏠", "💡", "📱", "🌐", "👕", "👟", "🎬", "🎵", "🎮", "🏋️",
    "❤️", "💊", "🎓", "🐾", "🎁", "✈️", "🔧", "📦", "🧽", "💼", "📈", "🏦", "💳", "💵", "↩️", "⋯")
private val COLORS = listOf(0xFFFFB68AL, 0xFFD0BCFFL, 0xFF9ECAFFL, 0xFFA8DAB5L, 0xFFFFB1C8L, 0xFFFFD58AL, 0xFF80DEEAL, 0xFFCAC4D0L)

/** New or edit category: name, spending/income, icon, color, monthly limit, archive. */
@Composable
private fun CategoryDialog(k: Category?, count: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(k?.name ?: "") }
    var type by remember { mutableStateOf(k?.type ?: "out") }
    var icon by remember { mutableStateOf(k?.icon ?: "🛒") }
    var color by remember { mutableStateOf(k?.color ?: COLORS[0]) }
    var limit by remember { mutableStateOf(k?.limit?.takeIf { it > 0 }?.let { (it / 100).toString() } ?: "") }
    var archived by remember { mutableStateOf(k?.archived ?: false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (k == null) "Nueva categoría" else "Editar categoría") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nombre") }, singleLine = true)
                // Existing ones keep their type (their movements already are spending or income)
                if (k == null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Gasto", type == "out") { type = "out" }; Pill("Ingreso", type == "in") { type = "in" }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EMOJIS.forEach { e ->
                        Box(Modifier.clip(M3Shapes.Cookie9).clickable { icon = e }) {
                            Glyph(e, M3Shapes.Cookie9, if (e == icon) Color(color.toInt()) else P.chip, if (e == icon) OnPastel else P.dim)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORS.forEach { c ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c.toInt())).clickable { color = c }) {
                            if (c == color) Text("✓", color = Color.Black, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
                if (type == "out") OutlinedTextField(limit, { limit = it.filter(Char::isDigit).take(7) }, label = { Text("Límite al mes (pesos, opcional)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (k != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Archivada (ya no sale al agregar)", Modifier.weight(1f)); Switch(archived, { archived = it })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                MoneyDb.get(ctx).saveCategory(Category(k?.id ?: UUID.randomUUID().toString(), name.trim(), type, icon, color,
                    if (type == "out") (limit.toLongOrNull() ?: 0) * 100 else 0, k?.position ?: count, archived))
                onDone()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar") } },
    )
}

private val ACC_EMOJIS = listOf("💵", "👛", "💳", "🏦", "💜", "🟢", "🔷", "📲", "🐷", "📈", "🔒", "🪙")
private val KINDS = listOf("debit" to "Débito", "cash" to "Efectivo", "savings" to "Ahorro", "credit" to "Crédito")

/** New or edit account: name, kind, icon, color, current balance, counts in the total, archived. */
@Composable
private fun AccountDialog(a: Account?, balance: Long?, count: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(a?.name ?: "") }
    var kind by remember { mutableStateOf(a?.kind ?: "debit") }
    var icon by remember { mutableStateOf(a?.icon ?: "💳") }
    var color by remember { mutableStateOf(a?.color ?: COLORS[1]) }
    val cur = balance ?: 0
    var neg by remember { mutableStateOf(cur < 0) }   // credit: «es deuda» (a refund can leave it in your favor)
    var bal by remember { mutableStateOf(if (a == null) "" else "%d.%02d".format(Math.abs(cur) / 100, Math.abs(cur) % 100)) }
    var inTotal by remember { mutableStateOf(a?.inTotal ?: true) }
    var archived by remember { mutableStateOf(a?.archived ?: false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (a == null) "Nueva cuenta" else "Editar cuenta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nombre (Nu, Cartera…)") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    KINDS.forEach { (k, s) -> Pill(s, kind == k) { if (k != kind) neg = if (k == "credit") cur <= 0 else cur < 0; kind = k } }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ACC_EMOJIS.forEach { e ->
                        Box(Modifier.clip(M3Shapes.Clover).clickable { icon = e }) {
                            Glyph(e, M3Shapes.Clover, if (e == icon) Color(color.toInt()) else P.chip, if (e == icon) OnPastel else P.dim)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORS.forEach { c ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c.toInt())).clickable { color = c }) {
                            if (c == color) Text("✓", color = Color.Black, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
                OutlinedTextField(bal, { bal = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
                    label = { Text(if (kind == "credit" && neg) "Lo que debes hoy" else "Saldo de hoy") },
                    isError = bal.isNotBlank() && evalCents(bal) == null,
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (kind == "credit") "Es deuda (apágalo si tienes saldo a favor)" else "Está en negativo", Modifier.weight(1f)); Switch(neg, { neg = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Cuenta en el total", Modifier.weight(1f)); Switch(inTotal, { inTotal = it }) }
                if (a != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("Archivada", Modifier.weight(1f)); Switch(archived, { archived = it }) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && (bal.isBlank() || evalCents(bal) != null), onClick = {
                val want = (evalCents(bal) ?: 0).let { if (neg) -it else it }
                // Balance = opening + movements: move the opening so today's balance is what you wrote
                val opening = (a?.opening ?: 0) + (want - cur)
                MoneyDb.get(ctx).saveAccount(Account(a?.id ?: UUID.randomUUID().toString(), name.trim(), icon, color, kind, opening,
                    inTotal, archived, a?.position ?: count))
                onDone()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar") } },
    )
}

/** What a movement does to one account's balance (−amount, +amount or 0). Pure. */
private fun effect(t: Tx?, id: String?): Long = if (t == null || id == null) 0 else balances(emptyList(), listOf(t))[id] ?: 0

/** «$2,340.00», or «debes $1,450.00» for a credit card that owes. */
private fun balText(a: Account, c: Long) = if (a.kind == "credit" && c < 0) "debes " + m(-c) else sm(c)

/** «−$150.00» instead of «$-150.00». */
private fun sm(c: Long) = (if (c < 0) "−" else "") + m(Math.abs(c))

/** One account in the carousel: icon, name, balance now and, once chosen, how it ends. */
@Composable
private fun AccCard(a: Account, now: Long, after: Long?, on: Boolean, accent: Color, disabled: Boolean, click: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    val sub = when {
        disabled -> "es el origen"
        after == null -> null
        after == now -> "sin cambio"
        a.kind == "credit" && after < 0 -> "deberás " + m(-after)
        after > now -> "tendrá " + sm(after)
        else -> "queda " + sm(after)
    }
    Column(Modifier.widthIn(min = 152.dp, max = 200.dp).clip(shape).background(if (on) accent.copy(alpha = .16f) else P.card)
        .then(if (on) Modifier.border(2.dp, accent, shape) else Modifier)
        .selectable(selected = on, enabled = !disabled, role = Role.RadioButton, onClick = click)
        .clearAndSetSemantics {
            contentDescription = a.name + ", " + (if (disabled) "es el origen" else balText(a, now)) + (sub?.takeIf { !disabled }?.let { ", $it" } ?: "")
            selected = on; if (disabled) disabled()
        }.padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)) {
        // Icon beside the name (not above it): lower cards, so two carousels fit in a transfer
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.alpha(if (disabled) .4f else 1f)) { Glyph(a.icon, M3Shapes.Clover, Color(a.color.toInt()), size = 24.dp) }
            Text(a.name, color = P.dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (disabled) "—" else balText(a, now), color = if (disabled) P.dim else P.text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        // The line is always there (empty until there's an amount), so the card doesn't jump
        Text(sub ?: " ", color = when { disabled || after == now -> P.dim; after != null && after < now -> P.red; else -> P.green },
            fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Accounts side by side; opens on the chosen one. */
@Composable
private fun AccCarousel(list: List<Account>, bal: Map<String, Long>, sel: String?, afterOf: (String) -> Long?, accent: Color,
                        disabledId: String? = null, pick: (String) -> Unit) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = list.indexOfFirst { it.id == sel }.coerceAtLeast(0))
    // Swapping or picking elsewhere brings the chosen card into view
    LaunchedEffect(sel) { list.indexOfFirst { it.id == sel }.takeIf { it >= 0 }?.let { i ->
        if (state.layoutInfo.visibleItemsInfo.none { it.index == i && it.offset >= 0 }) state.animateScrollToItem(i) } }
    if (list.isEmpty()) { Text("Aún no tienes cuentas: agrégalas en Dinero → Cuentas.", color = P.dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp)); return }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.fillMaxWidth()) {
        items(list, key = { it.id }) { a ->
            val now = bal[a.id] ?: 0
            // Also the account an edited movement leaves (it gets its money back)
            val after = afterOf(a.id)?.takeIf { a.id == sel || it != now }
            AccCard(a, now, after, a.id == sel, accent, a.id == disabledId) { pick(a.id) }
        }
    }
}

/** New or edit movement. Top: kind, accounts in a carousel with their balance and how they end, category, note.
 *  Bottom, always in reach: the amount right above its keypad (adds and subtracts). Editing can delete it. */
@Composable
private fun AddTxDialog(st: MoneyState, edit: Tx?, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var type by remember { mutableStateOf(edit?.type ?: "out") }
    var expr by remember { mutableStateOf(edit?.let { if (it.amount % 100 == 0L) "${it.amount / 100}" else "%d.%02d".format(Locale.US, it.amount / 100, it.amount % 100) } ?: "") }
    val accounts = st.accounts.filter { !it.archived || it.id == edit?.account || it.id == edit?.toAccount }
    // The account used most lately goes first
    val recentAcc = remember(st) { st.txs.take(60).groupingBy { it.account }.eachCount() }
    val accSorted = accounts.sortedByDescending { recentAcc[it.id] ?: 0 }
    var acc by remember { mutableStateOf(edit?.account ?: accSorted.firstOrNull()?.id) }
    var to by remember { mutableStateOf(edit?.toAccount?.takeIf { it != edit.account }) }
    var cat by remember { mutableStateOf(edit?.category) }
    var date by remember { mutableStateOf(edit?.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()) }
    var note by remember { mutableStateOf(edit?.note ?: "") }
    var allCat by remember { mutableStateOf(false) }
    var dateMenu by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val amount = evalCents(expr)
    val recentCat = remember(st) { st.txs.take(200).mapNotNull { it.category }.groupingBy { it }.eachCount() }
    val cats = st.categories.filter { it.type == type && (!it.archived || it.id == edit?.category) }.sortedByDescending { recentCat[it.id] ?: 0 }
    val today = LocalDate.now()
    val accent = when (type) { "out" -> P.red; "in" -> P.green; else -> P.blue }
    val byId = accounts.associateBy { it.id }
    val onAccent = if (P.dark) Color(0xFF1D1B20) else Color.White   // text over red/green/blue

    // The movement as it would be saved (without id/time), to show how each account ends
    val draft = if (amount != null && amount > 0 && acc != null) Tx("draft", type, amount, acc!!, toAccount = if (type == "move") to else null,
        amountTo = if (type == "move" && edit?.type == "move" && edit.amount == amount && edit.account == acc && edit.toAccount == to) edit.amountTo else null,
        category = null, date = date.toString()) else null
    // With no amount yet, an edited movement still shows what taking it out would leave
    fun after(id: String): Long? = if (draft == null && edit == null) null else (st.bal[id] ?: 0) - effect(edit, id) + effect(draft, id)
    val ok = !saving && draft != null && acc in byId && (type != "move" || (to != null && to != acc && to in byId))

    fun save() {
        if (saving) return
        saving = true   // a quick double tap doesn't save it twice
        val now = LocalTime.now()
        val time = when {
            edit != null && date.toString() == edit.date -> edit.time
            date == today -> "%02d:%02d".format(Locale.US, now.hour, now.minute)
            else -> null
        }
        // Editing keeps the id (it replaces it); a transfer edited keeps its other amount only if nothing changed
        MoneyDb.get(ctx).add(draft!!.copy(id = edit?.id ?: UUID.randomUUID().toString(), category = if (type == "move") null else cat,
            time = time, note = note.trim(), source = edit?.source ?: "manual"))
        onDone()
    }

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(P.bg).statusBarsPadding().navigationBarsPadding().imePadding()) {
            // Top: what and where (scrolls if it doesn't fit)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Cerrar sin guardar", onClick = onDone)
                        .semantics { contentDescription = "Cerrar" }, contentAlignment = Alignment.Center) { Text("✕", color = P.dim, fontSize = 22.sp) }
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(P.chip).padding(4.dp)) {
                        listOf("out" to "Gasto", "in" to "Ingreso", "move" to "Transferir").forEach { (k, s) ->
                            val on = type == k
                            val c = when (k) { "out" -> P.red; "in" -> P.green; else -> P.blue }
                            Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(if (on) c else Color.Transparent)
                                .selectable(selected = on, role = Role.Tab) { if (type != k) cat = null; type = k }, contentAlignment = Alignment.Center) {
                                Text(s, color = if (on) onAccent else P.dim, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                                    maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    if (edit != null) Box(Modifier.size(48.dp).clip(CircleShape).clickable { askDelete = true }
                        .clearAndSetSemantics { contentDescription = "Borrar movimiento" }, contentAlignment = Alignment.Center) { Text("🗑", fontSize = 19.sp) }
                }
                if (edit != null) Text("Editar movimiento", color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (type) { "move" -> "Sale de"; "in" -> "¿A qué cuenta?"; else -> "¿De qué cuenta?" }, color = P.dim, fontSize = 13.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Box {
                        val label = when (date) {
                            today -> "Hoy"; today.minusDays(1) -> "Ayer"; today.minusDays(2) -> "Antier"
                            else -> "" + date.dayOfMonth + " " + date.month.getDisplayName(TextStyle.SHORT, ES) + (if (date.year != today.year) " ${date.year}" else "")
                        }
                        Pill("📅 $label ▾", date != today) { dateMenu = true }
                        DropdownMenu(dateMenu, { dateMenu = false }) {
                            listOf("Hoy", "Ayer", "Antier").forEachIndexed { i, s ->
                                DropdownMenuItem(text = { Text(s) }, onClick = { date = today.minusDays(i.toLong()); dateMenu = false })
                            }
                            DropdownMenuItem(text = { Text("Otro día…") }, onClick = {
                                dateMenu = false
                                android.app.DatePickerDialog(ctx, { _, y, mo, d -> date = LocalDate.of(y, mo + 1, d) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                            })
                        }
                    }
                }
                AccCarousel(accSorted, st.bal, acc, ::after, if (type == "move") P.violet else accent) { acc = it; if (to == it) to = null }
                if (type == "move") {
                    // «Llega a» and the swap share one line (a row of its own made transfers not fit)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Llega a", color = P.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(14.dp)).background(P.chip)
                            .clickable(enabled = to != null) { val t = to; to = acc; acc = t }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                            Text("⇅  intercambiar", color = if (to != null) P.blue else P.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (accSorted.size < 2) Text("Para transferir necesitas al menos dos cuentas.", color = P.dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    else AccCarousel(accSorted, st.bal, to, ::after, P.blue, disabledId = acc) { to = it }
                } else {
                    Text(if (type == "in") "¿De qué?" else "¿En qué?", color = P.dim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
                    @Composable fun tile(k: Category) =
                        Column(Modifier.width(60.dp).clip(RoundedCornerShape(14.dp))
                            .selectable(selected = cat == k.id, role = Role.RadioButton) { cat = if (cat == k.id) null else k.id }
                            .clearAndSetSemantics { contentDescription = k.name; selected = cat == k.id }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Glyph(k.icon, M3Shapes.Cookie9, if (cat == k.id) Color(k.color.toInt()) else P.chip, if (cat == k.id) OnPastel else P.dim, 44.dp)
                            Text(k.name, color = if (cat == k.id) P.text else P.dim, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis, fontWeight = if (cat == k.id) FontWeight.Bold else FontWeight.Normal)
                        }
                    @Composable fun more() =
                        Column(Modifier.width(60.dp).clip(RoundedCornerShape(14.dp)).clickable { allCat = !allCat }
                            .clearAndSetSemantics { contentDescription = if (allCat) "Ver menos categorías" else "Ver todas las categorías" },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(P.chip), contentAlignment = Alignment.Center) {
                                Text(if (allCat) "▴" else "⋯", color = P.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(if (allCat) "Menos" else "Todas", color = P.dim, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
                        }
                    if (cats.isEmpty()) Text("No hay categorías de ${if (type == "in") "ingreso" else "gasto"}: créalas en Dinero → Categorías. Sin categoría, el movimiento no cuenta en el mes ni en las gráficas.",
                        color = P.dim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp))
                    else if (allCat) FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        cats.forEach { tile(it) }; more()
                    } else {
                        // The chosen one stays visible even if it isn't among the most used
                        val first = cats.take(10).let { l -> if (cat != null && l.none { it.id == cat }) cats.filter { it.id == cat } + l else l }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                            items(first, key = { it.id }) { tile(it) }
                            if (cats.size > first.size) item { more() }
                        }
                    }
                }
                // Compact note (a full text field with its floating label took too much height)
                BasicTextField(note, { note = it.take(60) }, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(color = P.text, fontSize = 15.sp),
                    cursorBrush = SolidColor(P.violet),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { contentDescription = "Nota (opcional)" },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(P.card)
                            .border(1.dp, P.chip, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                            if (note.isEmpty()) Text("✎  Nota (opcional)", color = P.dim, fontSize = 15.sp)
                            inner()
                        }
                    })
            }
            // Bottom: amount just above the keypad (hidden while the phone's keyboard is up for the note)
            if (!WindowInsets.isImeVisible) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    val summary = when (type) {
                        "move" -> listOfNotNull(acc?.let { byId[it]?.name }, to?.let { byId[it]?.name }).joinToString(" → ")
                            .let { if (to != null && byId[to]?.kind == "credit") "Pago de tarjeta · $it" else it }
                        else -> listOfNotNull(cats.firstOrNull { it.id == cat }?.name, acc?.let { byId[it]?.name }?.let { (if (type == "in") "a " else "de ") + it }).joinToString(" · ")
                    }
                    Column(Modifier.weight(1f).padding(bottom = 6.dp)) {
                        Text(summary, color = P.dim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (expr.any { it == '+' || it == '-' } || (amount == null && expr.isNotEmpty()))
                            Text(expr.replace("-", "−") + if (amount == null) "  (revísalo)" else "", color = if (amount == null) P.red else P.dim, fontSize = 12.sp, maxLines = 1)
                    }
                    val shown = if (amount == null) "$0" else sm(amount)
                    Text(shown, color = if (amount != null && amount < 0) P.red else accent, fontWeight = FontWeight.Bold, maxLines = 1,
                        fontSize = when { shown.length > 13 -> 28.sp; shown.length > 10 -> 32.sp; else -> 38.sp })
                }
                val keys = listOf("1", "2", "3", "⌫", "4", "5", "6", "+", "7", "8", "9", "-", ".", "0")
                keys.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { k ->
                            Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(18.dp))
                                .background(if (k in listOf("⌫", "+", "-")) P.chipStrong else P.chip)
                                .clickable { expr = press(expr, k) }
                                .semantics { contentDescription = when (k) { "⌫" -> "Borrar"; "+" -> "Más"; "-" -> "Menos"; "." -> "Punto"; else -> k } },
                                contentAlignment = Alignment.Center) {
                                Text(if (k == "-") "−" else k, color = P.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (row.size == 2) Box(Modifier.weight(2f).height(48.dp).clip(RoundedCornerShape(18.dp)).background(if (ok) (if (type == "move") P.blue else P.violet) else P.chip)
                            .clickable(enabled = ok) { save() }, contentAlignment = Alignment.Center) {
                            Text(if (type == "move") "Transferir" else "Guardar", color = if (!ok) P.dim else if (type == "move") onAccent else P.onViolet, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
    if (askDelete && edit != null) AlertDialog(onDismissRequest = { askDelete = false }, title = { Text("¿Borrar el movimiento?") },
        text = { Text("Se quita de tus cuentas y gráficas. No se puede deshacer.") },
        confirmButton = { TextButton(onClick = { MoneyDb.get(ctx).deleteTx(edit.id); askDelete = false; onDone() }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Cancelar") } })
}

/** One key of the amount keypad: no second point in a number, no more than 2 decimals, no two signs in a row. Pure. */
fun press(expr: String, k: String): String {
    if (k == "⌫") return expr.dropLast(1)
    val term = expr.takeLastWhile { it != '+' && it != '-' }
    return when {
        k == "." && '.' in term -> expr
        k.all(Char::isDigit) && term.substringAfter('.', "").length >= 2 && '.' in term -> expr
        (k == "+" || k == "-") && (expr.isEmpty() || expr.last() in "+-.") -> expr
        else -> (expr + k).take(24)
    }
}

/** «120+35.50-10» → cents; null if it doesn't make sense. Pure. */
fun evalCents(expr: String): Long? {
    if (expr.isBlank()) return null
    var total = 0L; var sign = 1; var cur = StringBuilder()
    fun flush(): Boolean {
        if (cur.isEmpty()) return true
        val s = cur.toString()
        if (s.count { it == '.' } > 1) return false
        val parts = s.split('.')
        val pesos = parts[0].ifEmpty { "0" }.toLongOrNull()?.takeIf { it <= 1_000_000_000L } ?: return false
        val cents = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0
        total += sign * (pesos * 100 + cents); cur = StringBuilder(); return true
    }
    for (ch in expr) when (ch) {
        '+', '-' -> { if (!flush()) return null; sign = if (ch == '+') 1 else -1 }
        else -> cur.append(ch)
    }
    if (!flush()) return null
    return total
}

/** Tonight's review: each movement caught from a bank notice, with the account and category it guessed. */
@Composable
private fun ReviewDialog(st: MoneyState, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(st.pending) }
    val accounts = st.accounts.filter { !it.archived }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(P.bg).statusBarsPadding().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("¿Están bien estos?", color = P.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("Los tomé de los avisos del banco. Corrige lo que haga falta y guárdalos.", color = P.dim, fontSize = 13.sp)
                }
                Text("✕", color = P.dim, fontSize = 22.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onDone).padding(12.dp))
            }
            // What you change in a card stays in the list (scrolling and «Guardar todos» use it)
            fun change(p: Pending, f: (Pending) -> Pending) { items = items.map { if (it.id == p.id) f(it) else it } }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.id }) { p ->
                    val acc = p.account; val cat = p.category; val type = p.type
                    var more by remember(p.id) { mutableStateOf(false) }
                    val time = java.time.Instant.ofEpochMilli(p.ts).atZone(java.time.ZoneId.systemDefault())
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card).padding(15.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.merchant.ifEmpty { p.bank }, color = P.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    Text(p.bank + " · " + dayTitle(time.toLocalDate().toString()).lowercase() + " %02d:%02d".format(time.hour, time.minute),
                                        color = P.dim, fontSize = 12.sp)
                                }
                                Text((if (type == "out") "−" else "+") + m(p.amount), color = if (type == "out") P.red else P.green,
                                    fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            }
                            Text(p.text.take(140), color = P.dim, fontSize = 11.5.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Pill("Gasto", type == "out") { if (type != "out") change(p) { it.copy(type = "out", category = null) } }
                                Pill("Ingreso", type == "in") { if (type != "in") change(p) { it.copy(type = "in", category = null) } }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val accs = accounts.sortedByDescending { it.id == acc }
                                (if (more) accs else accs.take(8)).forEach { a -> Pill(a.name, acc == a.id) { change(p) { it.copy(account = a.id) } } }
                                if (!more && accs.size > 8) Pill("Ver todas (+${accs.size - 8})", false) { more = true }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val ks = st.categories.filter { it.type == type && !it.archived }.sortedByDescending { it.id == cat }
                                (if (more) ks else ks.take(10)).forEach { k -> Pill(k.name, cat == k.id) { change(p) { it.copy(category = if (cat == k.id) null else k.id) } } }
                                if (!more && ks.size > 10) Pill("Ver todas (+${ks.size - 10})", false) { more = true }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Descartar", color = P.dim, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(P.chip)
                                        .clickable { MoneyDb.get(ctx).dropPending(p.id); items = items - p }.padding(11.dp))
                                Text(if (acc == null) "Elige la cuenta" else "✓ Guardar", color = if (acc == null) P.dim else P.onViolet,
                                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (acc == null) P.chip else P.violet)
                                        .clickable(enabled = acc != null) { MoneyDb.confirm(ctx, p, acc!!, cat, type); items = items - p }.padding(11.dp))
                            }
                        }
                    }
                }
            }
            val ready = items.filter { it.account != null }
            if (ready.isNotEmpty()) Text("Guardar ${if (ready.size == items.size) "todos" else "los ${ready.size} con cuenta"} como están",
                color = P.onGreen, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(P.green)
                    .clickable { ready.forEach { MoneyDb.confirm(ctx, it, it.account!!, it.category, it.type) }; items = items - ready.toSet() }.padding(13.dp))
            if (items.isEmpty()) LaunchedEffect(Unit) { onDone() }
        }
    }
}

private val MONTHS = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
private fun monthName(ym: String) = MONTHS[ym.substring(5, 7).toInt() - 1]
private fun short(c: Long): String { val p = Math.abs(c) / 100; return (if (c < 0) "−" else "") + if (p >= 1000) "$" + "%.1f".format(Locale.US, p / 1000.0) + "k" else "$$p" }

/** Charts: income vs spending, how much you saved each month, where it went, and your savings accounts growing. */
@Composable
private fun Charts(st: MoneyState, cats: Map<String, Category>) {
    var n by remember { mutableIntStateOf(6) }
    val lastYm = LocalDate.now().toString().take(7)
    val months = remember(st, n) { Logic.months(st.txs, lastYm, n) }
    val anim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(n, st) { anim.snapTo(0f); anim.animateTo(1f, androidx.compose.animation.core.tween(700)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(6, 12).forEach { k -> Pill("$k meses", n == k) { n = k } } }
        // Income vs spending
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card).padding(15.dp)) {
            Column {
                Text("Ingresos y gastos", color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                val max = (months.maxOfOrNull { maxOf(it.income, it.spending, Math.abs(it.saved)) } ?: 1).coerceAtLeast(1)
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(160.dp).padding(top = 10.dp)) {
                    // Three bars a month: income, spending and what you gained (violet) or lost (pink)
                    val slot = size.width / months.size; val bw = slot * 0.22f; val gap = 2.5f
                    val r = androidx.compose.ui.geometry.CornerRadius(bw / 2.5f)
                    months.forEachIndexed { i, mo ->
                        val x = i * slot + (slot - 3 * bw - 2 * gap) / 2
                        val hi = size.height * mo.income / max * anim.value; val hs = size.height * mo.spending / max * anim.value
                        val hn = size.height * Math.abs(mo.saved) / max * anim.value
                        drawRoundRect(P.green, androidx.compose.ui.geometry.Offset(x, size.height - hi), androidx.compose.ui.geometry.Size(bw, hi), r)
                        drawRoundRect(P.red, androidx.compose.ui.geometry.Offset(x + bw + gap, size.height - hs), androidx.compose.ui.geometry.Size(bw, hs), r)
                        drawRoundRect(if (mo.saved >= 0) P.violet else P.pink, androidx.compose.ui.geometry.Offset(x + 2 * (bw + gap), size.height - hn),
                            androidx.compose.ui.geometry.Size(bw, hn), r)
                    }
                }
                Row(Modifier.fillMaxWidth()) { months.forEach { Text(monthName(it.ym), color = P.dim, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
                Row(Modifier.padding(top = 6.dp)) {
                    Text("● ingresos  ", color = P.green, fontSize = 11.5.sp); Text("● gastos  ", color = P.red, fontSize = 11.5.sp)
                    Text("● ganaste  ", color = P.violet, fontSize = 11.5.sp); Text("● perdiste", color = P.pink, fontSize = 11.5.sp)
                }
            }
        }
        // Saved each month (trend)
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card).padding(15.dp)) {
            Column {
                // The month going on isn't over yet: the average is of the finished ones
                val done = months.filter { it.ym != lastYm }.ifEmpty { months }
                val avg = done.map { it.saved }.average().toLong()
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Lo que te quedó", color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    Text("promedio " + (if (avg < 0) "−" else "+") + m(Math.abs(avg)) + " al mes", color = if (avg < 0) P.red else P.green, fontSize = 12.sp)
                }
                Line(months.map { it.saved }, P.violet, anim.value, zero = true)
                Row(Modifier.fillMaxWidth()) {
                    months.forEach { mo -> Text(short(mo.saved), color = if (mo.saved < 0) P.red else P.dim, fontSize = 10.5.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
                }
            }
        }
        // Where it went this month
        val parts = remember(st) { Logic.byCategory(st.txs, lastYm) }
        if (parts.isNotEmpty()) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card).padding(15.dp)) {
            val palette = listOf(P.peach, P.violet, P.blue, P.green, P.pink, P.dim)
            val total = parts.sumOf { it.second }.coerceAtLeast(1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Canvas(Modifier.size(130.dp)) {
                    var start = -90f
                    parts.forEachIndexed { i, (_, v) ->
                        val sweep = 360f * v / total * anim.value
                        drawArc(palette[i % palette.size], start, (sweep - 2f).coerceAtLeast(0.5f), false,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(26.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Butt))
                        start += sweep
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Este mes", color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    parts.forEachIndexed { i, (k, v) ->
                        val name = when (k) { Logic.OTHERS -> "Otros"; null -> "Sin categoría"; else -> cats[k]?.name ?: "?" }
                        Row {
                            Text("● ", color = palette[i % palette.size], fontSize = 12.5.sp)
                            Text("$name ${m(v)}", color = P.text, fontSize = 12.5.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        // Savings accounts
        val saving = st.accounts.filter { it.kind == "savings" && !it.archived }
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.moneyBg).padding(15.dp)) {
            if (saving.isEmpty()) Text("Marca tus cuentas de ahorro (Cuentas → toca una → «Ahorro») y aquí verás cómo crecen mes a mes.", color = P.moneyFg, fontSize = 13.sp)
            else Column {
                val series = remember(st, n) { Logic.balanceByMonth(st.accounts, st.txs, saving.map { it.id }.toSet(), lastYm, n) }
                val now = series.last().second; val first = series.first().second
                Text("Tu ahorro", color = P.moneyFg, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text((if (now < 0) "−" else "") + m(Math.abs(now)), color = P.moneyFg, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text((if (now >= first) "+" else "−") + m(Math.abs(now - first)) + " en $n meses · " + saving.joinToString(", ") { it.name },
                    color = if (now >= first) P.green else P.red, fontSize = 12.sp)
                Line(series.map { it.second }, P.green, anim.value, zero = false, fill = true)
                Row(Modifier.fillMaxWidth()) { series.forEach { Text(monthName(it.first), color = P.moneyFg.copy(alpha = .7f), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) } }
            }
        }
    }
}

/** A smooth line with dots (and an optional soft fill); with [zero], a dashed line marks $0. */
@Composable
private fun Line(values: List<Long>, color: Color, progress: Float, zero: Boolean, fill: Boolean = false) {
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(120.dp).padding(vertical = 10.dp)) {
        if (values.isEmpty()) return@Canvas
        val lo = minOf(values.min(), if (zero) 0 else values.min()); val hi = maxOf(values.max(), if (zero) 0 else values.max())
        val span = (hi - lo).coerceAtLeast(1).toFloat()
        val slot = size.width / values.size
        fun y(v: Long) = size.height - (v - lo) / span * size.height
        val pts = values.mapIndexed { i, v -> androidx.compose.ui.geometry.Offset(slot * i + slot / 2, y(v)) }
        if (zero) drawLine(P.dim.copy(alpha = .4f), androidx.compose.ui.geometry.Offset(0f, y(0)), androidx.compose.ui.geometry.Offset(size.width, y(0)),
            strokeWidth = 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        val shown = (pts.size * progress).toInt().coerceIn(1, pts.size)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until shown) {
                val a = pts[i - 1]; val b = pts[i]; val mx = (a.x + b.x) / 2
                cubicTo(mx, a.y, mx, b.y, b.x, b.y)
            }
        }
        if (fill) {
            val area = androidx.compose.ui.graphics.Path().apply { addPath(path); lineTo(pts[shown - 1].x, size.height); lineTo(pts[0].x, size.height); close() }
            drawPath(area, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(color.copy(alpha = .35f), Color.Transparent)))
        }
        drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        for (i in 0 until shown) drawCircle(if (values[i] < 0) P.red else color, 4.5.dp.toPx(), pts[i])
    }
}
