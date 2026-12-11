package ai.shuyan.studygo.ui.toast

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.shuyan.studygo.core.motion.SgMotion
import kotlinx.coroutines.delay

/**
 * 并行浮层提示：每条提示独立计时、同时显示，不像 SnackbarHost 那样排队。
 */
data class SgToastMessage(val id: Long, val text: String)

class SgToastState {
    val items = mutableStateListOf<SgToastMessage>()
    private var nextId = 0L

    fun show(text: String) {
        items.add(SgToastMessage(nextId++, text))
    }

    fun dismiss(id: Long) {
        items.removeAll { it.id == id }
    }
}

@Composable
fun rememberSgToastState(): SgToastState = remember { SgToastState() }

@Composable
fun SgToastHost(state: SgToastState, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        state.items.forEach { message ->
            key(message.id) {
                val id = message.id
                SgToastItem(
                    text = message.text,
                    lifetimeMillis = 1400,
                    onGone = { state.dismiss(id) }
                )
            }
        }
    }
}

@Composable
private fun SgToastItem(text: String, lifetimeMillis: Long, onGone: () -> Unit) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
        delay(lifetimeMillis)
        visible = false
        delay(150)
        onGone()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(SgMotion.FAST, easing = SgMotion.Enter)) +
            slideInVertically(tween(SgMotion.STANDARD, easing = SgMotion.Enter)) { it / 2 },
        exit = fadeOut(tween(SgMotion.FAST, easing = SgMotion.Exit))
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}
