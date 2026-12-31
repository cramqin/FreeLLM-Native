package com.cramqin.freellmnative.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cramqin.freellmnative.server.FreeLLMServerService
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Clear
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun LogsPage(
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onShowSnackbar: (String) -> Unit
) {
    val context = LocalContext.current
    val logs by FreeLLMServerService.recentLogs.collectAsState()
    val listState = rememberLazyListState()
    var autoScroll by remember { mutableStateOf(true) }

    LaunchedEffect(logs.size) {
        if (autoScroll && logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 80.dp
            )
    ) {
        // Log Actions Bar
        Card(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = autoScroll,
                        onCheckedChange = { autoScroll = it }
                    )
                    Text(
                        text = "Auto-scroll",
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val allLogs = logs.joinToString("\n")
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("FreeLLMAPI Logs", allLogs))
                            onShowSnackbar("Copied ${logs.size} log lines to clipboard")
                        }
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Copy,
                            contentDescription = "Copy Logs",
                            modifier = Modifier.size(16.dp)
                        )
                        Text(text = " Copy", fontSize = 13.sp)
                    }

                    Button(
                        onClick = {
                            FreeLLMServerService.clearLogs()
                            onShowSnackbar("Logs cleared")
                        }
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Clear,
                            contentDescription = "Clear Logs",
                            modifier = Modifier.size(16.dp)
                        )
                        Text(text = " Clear", fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Console Log Stream Box
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1E1E1E))
                .padding(10.dp)
        ) {
            if (logs.isEmpty()) {
                Text(
                    text = "No server logs yet. Start the server to see real-time Node.js stdout / stderr.",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color.Gray,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(logs) { line ->
                        Text(
                            text = line,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = when {
                                line.startsWith("[Error]") || line.contains("error", ignoreCase = true) -> Color(0xFFFF6B6B)
                                line.startsWith("[Server]") || line.contains("running", ignoreCase = true) -> Color(0xFF69DB7C)
                                line.startsWith("[Sync]") -> Color(0xFF4DABF7)
                                else -> Color(0xFFE9ECEF)
                            },
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }
    }
}
