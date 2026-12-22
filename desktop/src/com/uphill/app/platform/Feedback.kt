package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Toolkit

/** Computers don't buzz: ticking a task is silent, and the end of a focus session plays the system sound. */
class Feedback {
    fun ticked() {}
    fun sessionEnded() = Toolkit.getDefaultToolkit().beep()
}

@Composable
fun rememberFeedback(): Feedback = remember { Feedback() }
