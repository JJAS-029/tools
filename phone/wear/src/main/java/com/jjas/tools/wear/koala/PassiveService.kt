package com.jjas.tools.wear.koala

import android.util.Log
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.ExerciseTrackedStatus
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState

/** Receives steps and asleep/awake from Health Services, even with the app closed. */
class PassiveService : PassiveListenerService() {

    override fun onNewDataPointsReceived(dataPoints: DataPointContainer) {
        ActivityRepo.init(this)
        dataPoints.getData(DataType.DISTANCE_DAILY).lastOrNull()?.value?.let { ActivityRepo.onDistance(it) }
        val steps = dataPoints.getData(DataType.STEPS_DAILY).lastOrNull()?.value ?: return
        ActivityRepo.onSteps(steps, System.currentTimeMillis())
        Log.i("KoalaActivity", "steps today: $steps")
    }

    override fun onUserActivityInfoReceived(info: UserActivityInfo) {
        ActivityRepo.init(this)
        StepCounter.updateAsync(this) // a good moment to read the hardware counter
        // A bike ride tracked by another app (Samsung Health…): log its km when it ends.
        val ex = info.exerciseInfo
        val otherBike = info.userActivityState == UserActivityState.USER_ACTIVITY_EXERCISE &&
            ex?.exerciseType == ExerciseType.BIKING &&
            ex.exerciseTrackedStatus == ExerciseTrackedStatus.OTHER_APP_IN_PROGRESS
        ActivityRepo.onOtherAppBike(otherBike, this)
        val asleep = info.userActivityState == UserActivityState.USER_ACTIVITY_ASLEEP
        ActivityRepo.onActivityState(asleep, info.stateChangeTime.toEpochMilli())
        Log.i("KoalaActivity", "activity state: ${info.userActivityState}")
    }
}
