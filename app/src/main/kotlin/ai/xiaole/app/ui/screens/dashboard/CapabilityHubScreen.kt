package ai.xiaole.app.ui.screens.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text

data class HubAction(
    val title: String,
    val summary: String,
    val onClick: () -> Unit,
)

@Composable
fun CapabilityHubScreen(
    title: String,
    summary: String,
    actions: List<HubAction>,
    modifier: Modifier = Modifier,
    notice: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF06111F), Color(0xFF081A2D), Color(0xFF050B14)),
                ),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, color = Color(0xFFEAF7FF), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(summary, color = Color(0xFF8FB3C9), fontSize = 14.sp)
            actions.forEach { action ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0x99102035))
                        .clickable(onClick = action.onClick)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            action.title,
                            color = Color(0xFFF2FBFF),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(action.summary, color = Color(0xFF8FB3C9), fontSize = 13.sp)
                    }
                    Text("›", color = Color(0xFF52D6FF), fontSize = 22.sp)
                }
            }
            notice?.let {
                Text(
                    text = it,
                    color = Color(0xFFFFC857),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x331A2635))
                        .padding(14.dp),
                )
            }
        }
    }
}
