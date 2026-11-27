package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.disabled

@Composable
fun ArcstreamCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().arcstreamSurface(card = true).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
fun ArcstreamAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.defaultMinSize(minHeight = 46.dp).arcstreamSurface(50.dp, 4.dp)
        .clickable(enabled = enabled, onClick = onClick).semantics { if (!enabled) disabled() }.padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (enabled) ArcstreamDesign.blue else ArcstreamDesign.muted,
            fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ArcstreamField(label: String, value: String, onValueChange: (String) -> Unit, secret: Boolean = false, singleLine: Boolean = true) {
    var revealed by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label.uppercase(), color = ArcstreamDesign.navy, fontSize = 10.5.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().background(Color(0xFFDCE8F6).copy(alpha = .72f), RoundedCornerShape(16.dp))
            .border(1.dp, Color.White.copy(alpha = .8f), RoundedCornerShape(16.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(value, onValueChange, singleLine = singleLine,
                minLines = if (singleLine) 1 else 3, maxLines = if (singleLine) 1 else 8,
                textStyle = TextStyle(color = ArcstreamDesign.text, fontSize = 13.5.sp),
                cursorBrush = SolidColor(ArcstreamDesign.blue),
                visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.weight(1f))
            if (secret) TextButton(onClick = { revealed = !revealed }) { Text(if (revealed) "Hide" else "Show") }
        }
    }
}

@Composable
fun ArcstreamDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    // Read the host viewport before entering Dialog's window configuration.
    // Deriving a wrap-content dialog's max height from its own window can
    // trigger repeated resize/layout cycles on native Android rendering.
    val maxHeight = (LocalConfiguration.current.screenHeightDp * .8f).dp
    key(title) {
    Dialog(onDismissRequest = onDismiss) {
        ArcstreamTheme {
            ArcstreamCard(Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
                Text(title, color = ArcstreamDesign.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                content()
            }
        }
    }
    }
}

@Composable
fun ArcstreamPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(ArcstreamDesign.background))
        .statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ArcstreamAction("Back", onClick = onBack)
            Text(title, modifier = Modifier.weight(1f), color = ArcstreamDesign.text, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
        }
        content()
    }
}

/** Bounded disclosure sections keep the canvas and primary actions reachable. */
@Composable
fun ArcstreamDisclosure(title: String, content: @Composable () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ArcstreamAction((if (expanded) "▾ " else "▸ ") + title, onClick = { expanded = !expanded })
    if (expanded) content()
}

/** Action groups wrap rather than shrinking the last action to zero width. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArcstreamActionGroup(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}
