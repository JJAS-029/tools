package com.jjas.tools.phone

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jjas.tools.phone.rides.RideSync
import com.jjas.tools.phone.ui.HomeScreen
import com.jjas.tools.phone.ui.theme.JJASToolsTheme

/** Companion of the watch app: bike rides from Health Connect → the watch's bike battery. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RideSync.load(this)
        com.jjas.tools.phone.voice.VoiceNotes.load(this)
        com.jjas.tools.phone.watch.WatchState.load(this)
        com.jjas.tools.phone.brief.Brief.load(this)
        com.jjas.tools.phone.brief.Brief.schedule(this) // morning and night summary (alarms are lost on update/restart)
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7)
        com.jjas.tools.phone.metro.BalanceServer.start(this) // the Amazfit asks here for rides and the card balance
        com.jjas.tools.phone.ui.theme.ThemeSync.send(this) // wallpaper colors → watch (only if they changed)
        // The periodic check is scheduled by the first sync that has access (RideSync.sync).
        onReview(intent)
        enableEdgeToEdge()
        setContent { JJASToolsTheme { HomeScreen() } }
    }

    override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); onReview(intent) }

    private fun onReview(i: android.content.Intent?) {
        if (i?.getBooleanExtra("review", false) == true) com.jjas.tools.phone.money.MoneyNav.review.value = true
    }

    // NFC turned on from the quick panel while the app is open: start listening without a restart.
    private val nfcOn = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            if (i.getIntExtra(android.nfc.NfcAdapter.EXTRA_ADAPTER_STATE, 0) == android.nfc.NfcAdapter.STATE_ON) listen()
        }
    }

    // Tarjeta MI test reader: NFC only while the app is in front (nothing in the background).
    override fun onResume() {
        super.onResume()
        registerReceiver(nfcOn, android.content.IntentFilter(android.nfc.NfcAdapter.ACTION_ADAPTER_STATE_CHANGED))
        listen()
    }

    private fun listen() {
        android.nfc.NfcAdapter.getDefaultAdapter(this)?.enableReaderMode(this,
            { tag -> com.jjas.tools.phone.metro.MiCardProbe.reading(); com.jjas.tools.phone.metro.MiCardProbe.onTag(tag, applicationContext) },
            android.nfc.NfcAdapter.FLAG_READER_NFC_A or android.nfc.NfcAdapter.FLAG_READER_NFC_B or
                android.nfc.NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null)
    }

    override fun onPause() {
        super.onPause()
        runCatching { unregisterReceiver(nfcOn) }
        android.nfc.NfcAdapter.getDefaultAdapter(this)?.disableReaderMode(this)
    }
}
