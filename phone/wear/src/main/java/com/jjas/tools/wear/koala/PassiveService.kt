package com.jjas.tools.wear.koala

import android.util.Log
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState

/** Receives steps and asleep/awake from Health Services, even with the app closed. */
class PassiveService : PassiveListenerService() {

    override fun onNewDataPointsReceived(dataPoints: DataPointContainer) {
        ActivityRepo.init(this)
        val steps = dataPoints.getData(DataType.STEPS_DAILY).lastOrNull()?.value ?: return
        ActivityRepo.onSteps(steps, System.currentTimeMillis())
        Log.i("KoalaActivity", "steps today: $steps")
    }

    override fun onUserActivityInfoReceived(info: UserActivityInfo) {
        ActivityRepo.init(this)
        val asleep = info.userActivityState == UserActivityState.USER_ACTIVITY_ASLEEP
        ActivityRepo.onActivityState(asleep, info.stateChangeTime.toEpochMilli())
        Log.i("KoalaActivity", "activity state: ${info.userActivityState}")
    }
}
