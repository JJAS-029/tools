package com.jjas.tools.wear.koala

import com.jjas.tools.wear.R
import com.jjas.tools.wear.battery.BattRepo
import com.jjas.tools.wear.desk.DeskRepo
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** The Koala right now, from everything the watch knows (screen and tile). */
fun koalaNow(now: Long = System.currentTimeMillis()): Mirror {
    val d = ActivityRepo.day
    val todayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val t = LocalTime.now()
    return mirror(
        DayInput(
            steps = ActivityRepo.stepsToday(),
            stepGoal = d.stepGoal,
            sleepMin = ActivityRepo.sleepLastNight(),
            bikeToday = BattRepo.bike.trips.count { it.ts >= todayStart },
            asleepNow = d.asleepNow,
            hour = t.hour + t.minute / 60.0,
            petBoost = petBoostNow(d.petBoost, d.petTs, now),
            code = DeskRepo.codeInput(now),
        )
    )
}

/** Sprite for a pose (frame 0 or 1 of the two-frame animation). */
fun koalaSprite(pose: Pose, frame: Int = 0): Int = when (pose) {
    Pose.SLEEP -> if (frame == 0) R.drawable.ko_sleep_0 else R.drawable.ko_sleep_1
    Pose.SAD -> R.drawable.ko_sad
    Pose.HAPPY -> if (frame == 0) R.drawable.ko_happy_0 else R.drawable.ko_happy_1
    Pose.IDLE -> if (frame == 0) R.drawable.ko_idle_0 else R.drawable.ko_idle_1
    Pose.WORK -> if (frame == 0) R.drawable.ko_work_0 else R.drawable.ko_work_1
}
