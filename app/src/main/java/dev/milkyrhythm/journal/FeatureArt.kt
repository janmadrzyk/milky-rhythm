package dev.milkyrhythm.journal

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val EntryType.featureArt: Int
    @DrawableRes get() = when (this) {
        EntryType.Diaper -> R.drawable.ic_feature_diaper
        EntryType.Breastfeeding -> R.drawable.ic_feature_breastfeeding
        EntryType.Supplement -> R.drawable.ic_feature_bottle
        EntryType.Pumping -> R.drawable.ic_feature_pumped_milk
        EntryType.Weight -> R.drawable.ic_feature_weight
        EntryType.Other -> R.drawable.ic_feature_other
        EntryType.Calendar -> R.drawable.ic_feature_calendar
    }

internal val TimelineLane.featureArt: Int
    @DrawableRes get() = when (this) {
        TimelineLane.Pee -> R.drawable.ic_feature_pee
        TimelineLane.Poo -> R.drawable.ic_feature_poop
        else -> type.featureArt
    }

@Composable
internal fun FeatureLabel(
    @DrawableRes art: Int,
    label: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    size: Dp = 32.dp,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(painterResource(art), null, Modifier.size(size))
        Text(label, style = style)
    }
}

@Composable
internal fun CenteredEntryLabel(type: EntryType) {
    val iconSize = 32.dp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(painterResource(type.featureArt), null, Modifier.align(Alignment.CenterStart).size(iconSize))
        Text(
            text = type.label,
            modifier = Modifier.fillMaxWidth().padding(horizontal = iconSize + 6.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}
