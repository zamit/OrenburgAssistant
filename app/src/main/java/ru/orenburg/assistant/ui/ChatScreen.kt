package ru.orenburg.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.orenburg.assistant.data.Chip

@Composable
fun ChatScreen(onBack: () -> Unit) {
    val state = LocalApp.current
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { state.ensureChat() }
    LaunchedEffect(state.chat.size) {
        if (state.chat.isNotEmpty()) listState.animateScrollToItem(state.chat.size - 1)
    }

    fun send() {
        val t = input.trim()
        if (t.isEmpty()) return
        input = ""
        state.sendUserText(t)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        SubHeader("Помощник по ЖКХ", onBack = onBack) { Pill("ИИ", C.BlueL, C.Blue) }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(state.chat, key = { it.id }) { m ->
                if (m.fromUser) UserBubble(m.text)
                else BotMessage(m.text, m.chips, m.typing) { chip -> state.onChip(chip) }
            }
        }

        Row(
            Modifier.fillMaxWidth().background(C.Bg).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Написать сообщение…", fontSize = 14.sp, color = Color(0xFF9AA8BB)) },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color(0xFFB9D0FB), unfocusedBorderColor = C.Line,
                    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
                )
            )
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(C.Blue).clickable { send() },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Send, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Text(
            text, color = Color.White, fontSize = 14.sp, lineHeight = 19.sp,
            modifier = Modifier.widthIn(max = 290.dp).clip(RoundedCornerShape(16.dp, 16.dp, 6.dp, 16.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF2B6FF0), Color(0xFF1B56D6)))).padding(horizontal = 14.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun BotMessage(text: String, chips: List<Chip>, typing: Boolean, onChip: (Chip) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        BotAvatar()
        Column(Modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (typing) {
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 6.dp)).background(Color.White).padding(horizontal = 14.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    repeat(3) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF9DB0CA)))
                    }
                }
            } else {
                Text(
                    text, color = Color(0xFF22334A), fontSize = 14.sp, lineHeight = 19.sp,
                    modifier = Modifier.clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 6.dp)).background(Color.White)
                        .border(1.dp, C.Line, RoundedCornerShape(16.dp, 16.dp, 16.dp, 6.dp)).padding(horizontal = 14.dp, vertical = 11.dp)
                )
                chips.forEach { chip -> ChipButton(chip) { onChip(chip) } }
            }
        }
    }
}

@Composable
private fun BotAvatar() {
    Box(
        Modifier.size(30.dp).clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFF4B8BFF), Color(0xFF1D5FE0)))),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.SupportAgent, null, tint = Color.White, modifier = Modifier.size(19.dp)) }
}

@Composable
private fun ChipButton(chip: Chip, onClick: () -> Unit) {
    val icon: ImageVector = when (chip.icon) {
        "home" -> Icons.Rounded.Home
        "wrench" -> Icons.Rounded.Build
        "doc" -> Icons.Rounded.Description
        "dots" -> Icons.Rounded.MoreHoriz
        else -> Icons.Rounded.Description
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
            .border(1.dp, Color(0xFFDBE6FB), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(icon, null, tint = C.Blue, modifier = Modifier.size(18.dp))
        Text(chip.text, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1F3552), lineHeight = 17.sp)
    }
}
