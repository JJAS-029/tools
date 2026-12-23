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
        web.settings.userAgentString = web.settings.userAgentString + " JJASTools/1.0" // OSM asks apps to identify themselves
        // Below the status bar and above the navigation bar (edge-to-edge on Android 15+)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(web) { v, insets ->
            val b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom); insets
        }
        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest): Boolean {
                runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, r.url)) }
                return true
            }
        }
        web.loadDataWithBaseURL("https://jjas.local/", html(pts.toString()), "text/html", "utf-8", null)
        setContentView(web)
    }

    private fun html(points: String) = """
<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css">
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>html,body,#m{height:100%;margin:0;font-family:sans-serif}.b{display:inline-block;margin-top:6px;padding:6px 10px;border-radius:14px;background:#a8c7fa;color:#062e6f;text-decoration:none}</style>
</head><body><div id="m"></div><script>
const P = $points;
const ago = (ts) => { const m = Math.floor((Date.now() - ts) / 60000); return m < 1 ? 'hace un momento' : m < 60 ? 'hace ' + m + ' min' : m < 1440 ? 'hace ' + Math.floor(m / 60) + ' h' : 'hace ' + Math.floor(m / 1440) + ' d'; };
const go = (p) => 'https://www.google.com/maps/dir/?api=1&travelmode=walking&destination=' + p.lat + ',' + p.lon;
if (typeof L === 'undefined') {
  // Sin internet para el mapa: la lista con «Cómo llegar» (Google Maps la abre aunque sea sin mapa aquí)
  document.getElementById('m').innerHTML = '<div style="padding:16px"><h3>Sin conexión para el mapa</h3>' +
    P.map(p => '<p><b>' + p.n + '</b> · ' + ago(p.ts) + '<br><a class="b" href="' + go(p) + '">Cómo llegar</a></p>').join('') + '</div>';
} else {
const m = L.map('m');
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {maxZoom: 19, attribution: '© OpenStreetMap'}).addTo(m);
const b = [];
P.forEach(p => {
  L.marker([p.lat, p.lon]).addTo(m).bindPopup('<b>' + p.n + '</b><br>' + ago(p.ts) + '<br><a class="b" href="' + go(p) + '">Cómo llegar</a>');
  b.push([p.lat, p.lon]);
});
if (b.length) m.fitBounds(b, {padding: [40, 40], maxZoom: 17}); else m.setView([19.4326, -99.1332], 12);
}
</script></body></html>"""
}
