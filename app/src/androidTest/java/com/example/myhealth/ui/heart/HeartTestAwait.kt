package com.example.myhealth.ui.heart

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

internal object HeartTestAwait {
    @JvmStatic fun submission(model: HeartViewModel) = runBlocking {
        withTimeout(5000) { model.state.first { it.submission != HeartViewModel.Submission.SAVING } }
        Unit
    }
}
