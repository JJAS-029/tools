package com.jjas.tools.wear.battery

import android.util.Log
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * Bike rides from the phone (Samsung Health → Health Connect → Data Layer), with the
 * real km. The system wakes this only when the phone sends a new list.
 */
class PhoneRidesService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != RIDES_PATH) return@forEach
            val json = DataMapItem.fromDataItem(e.dataItem).dataMap.getString("json") ?: return@forEach
            BattRepo.init(this)
            val n = BattRepo.logPhoneRides(this, json)
            Log.i("Ride", "phone rides: $n new")
        }
    }
}
