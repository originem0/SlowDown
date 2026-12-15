package com.sharonZ.slowdown.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object SlowDownDesign {
    val gutter = 16.dp
    val contentWidth = 680.dp
    val readingWidth = 520.dp
    val touchTarget = 48.dp
    val panel = RoundedCornerShape(20.dp)
    val button = RoundedCornerShape(16.dp)
    val field = RoundedCornerShape(14.dp)
    val banner = RoundedCornerShape(24.dp)

    // The onboarding flow still uses these shared tokens; new screens use the compact surface tokens above.
    object Spacing {
        val xxs = 4.dp
        val xs = 8.dp
        val sm = 12.dp
        val md = 16.dp
        val lg = 20.dp
        val xl = 24.dp
        val xxl = 32.dp
        val screenHorizontal = md
    }

    object Radius {
        val md = 12.dp
        val button = md
        val card = 24.dp
        val chip = 8.dp
        val searchBar = md
        val bottomSheet = 24.dp
        val dialog = 24.dp
        val avatar = 9999.dp
        val progressBar = 8.dp
    }

    object Shapes {
        val buttonShape = RoundedCornerShape(Radius.button)
        val cardShape = RoundedCornerShape(Radius.card)
        val chipShape = RoundedCornerShape(Radius.chip)
    }

    object Duration {
        const val breathingFull = 8_000
    }

    object Easing {
        val breathing = CubicBezierEasing(0.42f, 0.0f, 0.58f, 1.0f)
        val emphasized = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    }

    object Size {
        val iconSm = 20.dp
        val iconMd = 24.dp
        val touchTarget = 48.dp
        val avatarSm = 32.dp
        val avatarMd = 40.dp
        val buttonHeight = 48.dp
        val buttonHeightLg = 56.dp
    }

    object Border {
        val thin: Dp = 1.dp
    }
}

typealias DS = SlowDownDesign
