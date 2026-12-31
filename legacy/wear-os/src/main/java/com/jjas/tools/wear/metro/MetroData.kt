package com.jjas.tools.wear.metro

/**
 * CDMX Metro offline: 12 lines, 195 stations, routes and fares. Ported from the Huawei
 * version (legacy/huawei-watch/.../common/metrodata.js). Pure Kotlin for JUnit.
 */
data class Line(val id: String, val name: String, val color: Long, val stations: List<String>) {
    val ends: String get() = "${stations.first()} – ${stations.last()}"
}

val LINES = listOf(
    Line("1", "Línea 1", 0xFFF28AB2, listOf("Pantitlán", "Zaragoza", "Gómez Farías", "Blvd. Pto. Aéreo", "Balbuena",
        "Moctezuma", "San Lázaro", "Candelaria", "Merced", "Pino Suárez", "Isabel la Católica", "Salto del Agua",
        "Balderas", "Cuauhtémoc", "Insurgentes", "Sevilla", "Chapultepec", "Juanacatlán", "Tacubaya", "Observatorio")),
    Line("2", "Línea 2", 0xFF64B5F6, listOf("Cuatro Caminos", "Panteones", "Tacuba", "Cuitláhuac", "Popotla",
        "Colegio Militar", "Normal", "San Cosme", "Revolución", "Hidalgo", "Bellas Artes", "Allende", "Zócalo",
        "Pino Suárez", "San Antonio Abad", "Chabacano", "Viaducto", "Xola", "Villa de Cortés", "Nativitas",
        "Portales", "Ermita", "General Anaya", "Tasqueña")),
    Line("3", "Línea 3", 0xFFB5C95A, listOf("Indios Verdes", "Deportivo 18 de Marzo", "Potrero", "La Raza", "Tlatelolco",
        "Guerrero", "Hidalgo", "Juárez", "Balderas", "Niños Héroes", "Hospital General", "Centro Médico", "Etiopía",
        "Eugenia", "División del Norte", "Zapata", "Coyoacán", "Viveros", "M. Á. de Quevedo", "Copilco", "Universidad")),
    Line("4", "Línea 4", 0xFF7CE0D3, listOf("Martín Carrera", "Talismán", "Bondojito", "Consulado", "Canal del Norte",
        "Morelos", "Candelaria", "Fray Servando", "Jamaica", "Santa Anita")),
    Line("5", "Línea 5", 0xFFFFD54F, listOf("Politécnico", "Instituto del Petróleo", "Autobuses del Norte", "La Raza",
        "Misterios", "Valle Gómez", "Consulado", "Eduardo Molina", "Aragón", "Oceanía", "Terminal Aérea", "Hangares",
        "Pantitlán")),
    Line("6", "Línea 6", 0xFFFF7961, listOf("El Rosario", "Tezozómoc", "UAM-Azcapotzalco", "Ferrería", "Norte 45",
        "Vallejo", "Instituto del Petróleo", "Lindavista", "Deportivo 18 de Marzo", "La Villa-Basílica", "Martín Carrera")),
    Line("7", "Línea 7", 0xFFFFAB40, listOf("El Rosario", "Aquiles Serdán", "Camarones", "Refinería", "Tacuba",
        "San Joaquín", "Polanco", "Auditorio", "Constituyentes", "Tacubaya", "San Pedro de los Pinos", "San Antonio",
        "Mixcoac", "Barranca del Muerto")),
    Line("8", "Línea 8", 0xFF66BB6A, listOf("Garibaldi", "Bellas Artes", "San Juan de Letrán", "Salto del Agua", "Doctores",
        "Obrera", "Chabacano", "La Viga", "Santa Anita", "Coyuya", "Iztacalco", "Apatlaco", "Aculco", "Escuadrón 201",
        "Atlalilco", "Iztapalapa", "Cerro de la Estrella", "UAM-I", "Constitución de 1917")),
    Line("9", "Línea 9", 0xFFC49A6C, listOf("Tacubaya", "Patriotismo", "Chilpancingo", "Centro Médico", "Lázaro Cárdenas",
        "Chabacano", "Jamaica", "Mixiuhca", "Velódromo", "Ciudad Deportiva", "Puebla", "Pantitlán")),
    Line("A", "Línea A", 0xFFBA68C8, listOf("Pantitlán", "Agrícola Oriental", "Canal de San Juan", "Tepalcates", "Guelatao",
        "Peñón Viejo", "Acatitla", "Santa Marta", "Los Reyes", "La Paz")),
    Line("B", "Línea B", 0xFF80CBC4, listOf("Buenavista", "Guerrero", "Garibaldi", "Lagunilla", "Tepito", "Morelos",
        "San Lázaro", "R. Flores Magón", "Romero Rubio", "Oceanía", "Deportivo Oceanía", "Bosque de Aragón",
        "Villa de Aragón", "Nezahualcóyotl", "Impulsora", "Río de los Remedios", "Múzquiz", "Ecatepec", "Olímpica",
        "Plaza Aragón", "Ciudad Azteca")),
    Line("12", "Línea 12", 0xFFE6C26E, listOf("Mixcoac", "Insurgentes Sur", "Hosp. 20 de Noviembre", "Zapata",
        "Parque de los Venados", "Eje Central", "Ermita", "Mexicaltzingo", "Atlalilco", "Culhuacán",
        "San Andrés Tomatlán", "Lomas Estrella", "Calle 11", "Periférico Oriente", "Tezonco", "Olivos", "Nopalera",
        "Zapotitlán", "Tlaltenco", "Tláhuac")),
)

fun line(id: String): Line? = LINES.firstOrNull { it.id == id }

/** Every station once (163; the official 195 counts each transfer once per line). */
val ALL_STATIONS: List<String> = LINES.flatMap { it.stations }.distinct()

/** The other lines at this station (transfers). */
fun transfersAt(station: String, except: String? = null): List<String> =
    LINES.filter { it.id != except && station in it.stations }.map { it.id }

/** One part of a route on one line: from → to, [stops] stations, heading to [toward] (the terminal). */
data class Leg(val line: String, val from: String, val to: String, val stops: Int, val toward: String)

/** A full route: its legs, total stations and estimated minutes. */
data class Route(val legs: List<Leg>) {
    val stops: Int get() = legs.sumOf { it.stops }
    val transfers: Int get() = (legs.size - 1).coerceAtLeast(0)
    val minutes: Int get() = stops * MIN_PER_STOP + transfers * MIN_PER_TRANSFER
    val from: String get() = legs.first().from
    val to: String get() = legs.last().to
}

const val MIN_PER_STOP = 2
const val MIN_PER_TRANSFER = 4
private const val TRANSFER_WEIGHT = 3 // a transfer "costs" like 3 stations (fewer changes wins ties)

/**
 * Shortest route (Dijkstra over line|station; a transfer weighs 3 stations).
 * null = unknown station or same station.
 */
fun findRoute(from: String, to: String): Route? =
    // Routes never change: computed once per pair, not on every redraw (battery audit 6, H6).
    synchronized(routeCache) { routeCache.getOrPut(from to to) { Optional(computeRoute(from, to)) }.value }

private class Optional<T>(val value: T?)
private val routeCache = HashMap<Pair<String, String>, Optional<Route>>()

private fun computeRoute(from: String, to: String): Route? {
    if (from == to || from !in ALL_STATIONS || to !in ALL_STATIONS) return null
    data class Node(val line: String, val st: String)
    val dist = HashMap<Node, Int>()
    val prev = HashMap<Node, Node>()
    val queue = java.util.PriorityQueue<Pair<Int, Node>>(compareBy { it.first })
    LINES.filter { from in it.stations }.forEach { val n = Node(it.id, from); dist[n] = 0; queue += 0 to n }
    var end: Node? = null
    while (queue.isNotEmpty()) {
        val (d, cur) = queue.poll()
        if (d > (dist[cur] ?: Int.MAX_VALUE)) continue
        if (cur.st == to) { end = cur; break }
        val ln = line(cur.line)!!
        val i = ln.stations.indexOf(cur.st)
        val next = buildList {
            if (i > 0) add(Node(ln.id, ln.stations[i - 1]) to 1)
            if (i < ln.stations.size - 1) add(Node(ln.id, ln.stations[i + 1]) to 1)
            transfersAt(cur.st, ln.id).forEach { add(Node(it, cur.st) to TRANSFER_WEIGHT) }
        }
        for ((n, w) in next) {
            val nd = d + w
            if (nd < (dist[n] ?: Int.MAX_VALUE)) { dist[n] = nd; prev[n] = cur; queue += nd to n }
        }
    }
    var p: Node = end ?: return null
    val path = mutableListOf(p)
    while (true) { p = prev[p] ?: break; path.add(0, p) }
    // Consecutive stations on one line → a leg (a transfer step is the same station on another line).
    val legs = mutableListOf<Leg>()
    for (step in path) {
        val last = legs.lastOrNull()
        if (last == null || last.line != step.line) legs += Leg(step.line, step.st, step.st, 0, "")
        else legs[legs.size - 1] = last.copy(to = step.st, stops = last.stops + 1)
    }
    return Route(legs.filter { it.stops > 0 }.map { l ->
        val s = line(l.line)!!.stations
        l.copy(toward = if (s.indexOf(l.to) > s.indexOf(l.from)) s.last() else s.first())
    })
}

/** The stations you go through, in order, after the first one (what «Llegué a la siguiente» walks). */
data class Stop(val station: String, val line: String, val transferHere: Boolean)

fun stopsOf(r: Route): List<Stop> = r.legs.flatMapIndexed { li, leg ->
    val s = line(leg.line)!!.stations
    val a = s.indexOf(leg.from); val b = s.indexOf(leg.to)
    val seq = if (b > a) s.subList(a + 1, b + 1) else s.subList(b, a).reversed()
    seq.mapIndexed { i, st -> Stop(st, leg.line, transferHere = i == seq.size - 1 && li < r.legs.size - 1) }
}

/** The leg you're on after passing [pos] stations (for «Línea 1 · dir. Observatorio» during the trip). */
fun legAt(r: Route, pos: Int): Leg {
    var acc = 0
    for (l in r.legs) { acc += l.stops; if (pos < acc) return l }
    return r.legs.last()
}

/** "1 viaje" / "3 viajes". */
fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

// ---------- Tarjeta MI (balance in cents: the card itself counts in cents) ----------
enum class Fare(val label: String, val cents: Int) { METRO("Metro", 500), METROBUS("Metrobús", 600), CABLEBUS("Cablebús", 700), TREN("Tren Ligero", 300) }

fun canPay(balanceCents: Int, fare: Fare = Fare.METRO): Boolean = balanceCents >= fare.cents

fun tripsLeft(balanceCents: Int, fare: Fare = Fare.METRO): Int = (balanceCents / fare.cents).coerceAtLeast(0)

/** "$33.00". */
fun money(cents: Int): String = "$" + "%d.%02d".format(cents / 100, Math.abs(cents % 100))

/** Low balance: warn once when it drops below 2 Metro trips. */
fun crossedLow(before: Int, after: Int): Boolean = tripsLeft(before) >= 2 && tripsLeft(after) < 2
