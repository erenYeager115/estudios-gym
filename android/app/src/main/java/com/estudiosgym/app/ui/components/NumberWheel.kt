package com.estudiosgym.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val ITEM = 48.dp
private const val VISIBLE = 5

/** Selector de rueda: el valor del centro es el elegido. No necesita teclado. */
@Composable
fun <T> NumberWheel(values: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    // Si cambia el rango (el mínimo del peso objetivo, por ejemplo) la rueda se recoloca.
    key(values.firstOrNull(), values.size) {
        val state = rememberLazyListState(initialFirstVisibleItemIndex = values.indexOf(selected).coerceAtLeast(0))
        val scope = rememberCoroutineScope()
        val select by rememberUpdatedState(onSelect)
        val centred by remember {
            derivedStateOf {
                val layout = state.layoutInfo
                val middle = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
                layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - middle) }?.index
            }
        }
        LaunchedEffect(state) {
            snapshotFlow { centred }.distinctUntilChanged().collect { index -> index?.let { values.getOrNull(it) }?.let(select) }
        }
        Box(Modifier.width(160.dp).height(ITEM * VISIBLE), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxWidth().height(ITEM).clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
            )
            LazyColumn(
                state = state,
                flingBehavior = rememberSnapFlingBehavior(state),
                contentPadding = PaddingValues(vertical = ITEM * (VISIBLE / 2)),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().height(ITEM * VISIBLE),
            ) {
                itemsIndexed(values) { index, value ->
                    Box(
                        Modifier.fillMaxWidth().height(ITEM).clickable { scope.launch { state.animateScrollToItem(index) } },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label(value),
                            style = if (index == centred) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyLarge,
                            color = if (index == centred) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
