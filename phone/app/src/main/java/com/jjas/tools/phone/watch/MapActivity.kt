package com.jjas.tools.phone.watch

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Your watch places on a map (OpenStreetMap through Leaflet, no account or key). Tapping a pin
 * shows its name and since when; «Cómo llegar» opens Google Maps walking.
 */
class MapActivity : ComponentActivity() {
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WatchState.load(this)
        val pts = JSONArray()
        WatchState.places.value.forEach {
            pts.put(JSONObject().put("n", it.name).put("lat", it.lat).put("lon", it.lon).put("ts", it.ts))
        }
        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.settings.userAgentString = web.settings.userAgentString + " JJASTools/1.0" // OSM asks apps to identify themselves
        // Below the status bar and above the navigation bar (edge-to-edge on Android 15+)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(web) { v, insets ->
            val b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest): Boolean {
                // Only «Cómo llegar» (Google Maps); anything else stays put
                val u = r.url
                if (u.scheme == "https" && u.host == "www.google.com" && u.path.orEmpty().startsWith("/maps"))
                    runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, u)) }
                return true
            }
        }
        web.loadDataWithBaseURL("https://jjas.local/", html(pts.toString()), "text/html", "utf-8", null)
        setContentView(web)
    }

    private fun asset(name: String) = runCatching { assets.open(name).bufferedReader().use { it.readText() } }.getOrDefault("")

    // Leaflet goes inside the page (bundled 1.9.4, same hash as the official SRI): no CDN, only the map tiles
    private fun html(points: String) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>${asset("leaflet/leaflet.css")}</style>
<script>${asset("leaflet/leaflet.js")}</script>
<style>html,body,#m{height:100%;margin:0;font-family:sans-serif}.b{display:inline-block;margin-top:6px;padding:6px 10px;border-radius:14px;background:#a8c7fa;color:#062e6f;text-decoration:none}</style>
</head><body><div id="m"></div><script>
const P = $points;
const ago = (ts) => { const m = Math.floor((Date.now() - ts) / 60000); return m < 1 ? 'hace un momento' : m < 60 ? 'hace ' + m + ' min' : m < 1440 ? 'hace ' + Math.floor(m / 60) + ' h' : 'hace ' + Math.floor(m / 1440) + ' d'; };
const el = (tag, text, cls) => { const e = document.createElement(tag); if (text) e.textContent = text; if (cls) e.className = cls; return e; };
const card = (p) => { const d = el('div'); d.append(el('b', p.n), el('br'), document.createTextNode(ago(p.ts)), el('br'));
  const a = el('a', 'Cómo llegar', 'b'); a.href = go(p); d.append(a); return d; };
const go = (p) => 'https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=' + p.lat + ',' + p.lon;
if (typeof L === 'undefined') {
  // Sin internet para el mapa: la lista con «Cómo llegar» (Google Maps la abre aunque sea sin mapa aquí)
  const box = el('div'); box.style.padding = '16px'; box.append(el('h3', 'Sin conexión para el mapa'));
  P.forEach(p => { const c = card(p); c.style.marginBottom = '14px'; box.append(c); });
  document.getElementById('m').append(box);
} else {
const m = L.map('m');
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {maxZoom: 19, attribution: '© OpenStreetMap'}).addTo(m);
const b = [];
P.forEach(p => {
  L.circleMarker([p.lat, p.lon], {radius: 11, color: '#062e6f', weight: 3, fillColor: '#a8c7fa', fillOpacity: 1}).addTo(m)
    .bindTooltip(el('span', p.n), {permanent: true, direction: 'top', offset: [0, -10]}).bindPopup(card(p));
  b.push([p.lat, p.lon]);
});
if (b.length) m.fitBounds(b, {padding: [40, 40], maxZoom: 17}); else m.setView([19.4326, -99.1332], 12);
}
</script></body></html>"""
}
