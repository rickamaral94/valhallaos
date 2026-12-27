package org.valhallaos.launcher.game

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import kotlin.math.roundToInt

/** The screen connected by USB-C, or a wireless one. */
fun tvOf(context: Context): Display? =
    context.getSystemService(DisplayManager::class.java)
        .getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()

/** "LG TV · 3840×2160 a 60 Hz" */
fun Display.describe(): String = "$name · ${mode.physicalWidth}×${mode.physicalHeight} a ${mode.refreshRate.roundToInt()} Hz"
