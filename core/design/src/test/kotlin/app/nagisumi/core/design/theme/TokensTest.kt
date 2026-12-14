// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Pourya FA
package app.nagisumi.core.design.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class TokensTest {
    @Test
    fun backgroundIsTrueBlack() {
        assertEquals(Color(0xFF000000), NgColors.Background)
    }

    @Test
    fun accentIsNearWhite() {
        assertEquals(Color(0xFFE7E9EA), NgColors.Accent)
    }

    @Test
    fun cardRadiusIsTwentyDp() {
        val expected = CornerSize(20.dp)

        assertEquals(expected, NgRadius.Card.topStart)
        assertEquals(expected, NgRadius.Card.topEnd)
        assertEquals(expected, NgRadius.Card.bottomStart)
        assertEquals(expected, NgRadius.Card.bottomEnd)
    }

    @Test
    fun springUsesTelegramLikeDamping() {
        assertEquals(0.78f, NgMotion.spring<Float>().dampingRatio, 0.0f)
    }

    @Test
    fun typeScaleUsesSpecifiedSizes() {
        assertEquals(72.sp, NgType.clockLarge.fontSize)
        assertEquals(34.sp, NgType.largeTitle.fontSize)
        assertEquals(22.sp, NgType.title.fontSize)
        assertEquals(16.sp, NgType.body.fontSize)
        assertEquals(13.sp, NgType.label.fontSize)
        assertEquals(12.sp, NgType.caption.fontSize)
    }
}
