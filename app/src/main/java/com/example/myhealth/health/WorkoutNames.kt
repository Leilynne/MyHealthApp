package com.example.myhealth.health

import android.content.Context
import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.myhealth.R

object WorkoutNames {
    @JvmStatic fun forType(context: Context, type: Int?): String = context.getString(when(type) {
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> R.string.hc_running
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> R.string.hc_walking
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> R.string.hc_cycling
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> R.string.hc_swimming
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> R.string.hc_strength
        else -> R.string.hc_exercise_generic
    })
}
