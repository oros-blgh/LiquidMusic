package com.liquidmusic.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liquidmusic.app.R
import com.liquidmusic.app.ui.theme.LiquidColors

/** The Liquid mascot: a droplet wearing headphones (same artwork as the app icon). */
@Composable
fun LiquidMark(size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.ic_liquid_mark), contentDescription = null, modifier = modifier.size(size))
}

/** Mascot + lowercase "liquid" wordmark, used at the top of Home. */
@Composable
fun LiquidWordmark(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LiquidMark(34.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "liquid",
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.2).sp,
            color = LiquidColors.OnPrimaryText
        )
    }
}
