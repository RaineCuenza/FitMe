package com.fitme.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fitme.app.R

/** Full brand lockup; the artwork already includes the FitMe wordmark. */
@Composable
fun FitMeLogo(modifier: Modifier = Modifier, size: Dp = 64.dp) {
    Image(
        painter = painterResource(R.drawable.fitme_logo),
        contentDescription = stringResource(R.string.app_name),
        modifier = modifier.size(size),
        alignment = Alignment.Center,
        contentScale = ContentScale.Fit
    )
}
