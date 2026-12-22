package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import com.rm.interchange.res.Res
import com.rm.interchange.res.app_icon
import org.jetbrains.compose.resources.painterResource

/** The app's icon, for the desktop window. */
@Composable
fun appIcon(): Painter = painterResource(Res.drawable.app_icon)
