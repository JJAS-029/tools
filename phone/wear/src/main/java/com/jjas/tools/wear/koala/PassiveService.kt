package com.jjas.tools.wear.koala

import android.util.Log
import androidx.health.services.client.PassiveListenerService
import androidx.health.services.client.data.ExerciseTrackedStatus
import androidx.health.services.client.data.ExerciseType
import androidx.health.services.client.data.UserActivityInfo
import androidx.health.services.client.data.UserActivityState

/** Asleep / awake / exercising from Health Services, even with the app closed. */
class PassiveService : PassiveListenerService() {

    override fun onUserActivityInfoReceived(info: UserActivityInfo) {
        ActivityRepo.init(this)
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
