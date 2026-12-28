package com.abdulrahman.hardsubocr.ui

import com.abdulrahman.hardsubocr.ui.theme.fieldStyle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.ui.theme.Label

// ============================================================================ a line's tags as they are written (3.0.59)

/** The braces quiet, a tag's name in the accent, what it is set to in its second colour; the words as they are. */
private class TagInk(private val name: Color, private val value: Color, private val quiet: Color) : VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString): TransformedText {
        val t = text.text
        val said = buildAnnotatedString {
            append(t)
            var i = 0
            while (i < t.length) {
                val end = if (t[i] == '{') t.indexOf('}', i) else -1
                if (end < 0) { i++; continue }
                addStyle(SpanStyle(color = quiet), i, i + 1); addStyle(SpanStyle(color = quiet), end, end + 1)
                val inside = t.substring(i + 1, end)
                var k = i + 1
                if ('\\' !in inside) addStyle(SpanStyle(color = quiet), k, end)
                else for (tag in AssTag.list(inside)) {
                    val long = tag.toString().length
                    if (tag.name.isEmpty()) addStyle(SpanStyle(color = quiet), k, k + long)
                    else { addStyle(SpanStyle(color = name, fontWeight = FontWeight.SemiBold), k, k + 1 + tag.name.length); if (tag.body.isNotEmpty()) addStyle(SpanStyle(color = value), k + 1 + tag.name.length, k + long) }
                    k += long
                }
                i = end + 1
            }
        }
        return TransformedText(said, OffsetMapping.Identity)
    }
}

/** All of the line as its file has it, words and tags, written by hand; for several lines, tags that are put before each of them. */
@Composable
internal fun RawTags(hands: LineHands) {
    val ed = hands.ed
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val several = hands.lines.size > 1
    val i = hands.lines.firstOrNull() ?: return
    val now = if (several) "" else hands.first?.text ?: ""
    var field by remember(several) { mutableStateOf(TextFieldValue(now, TextRange(now.length))) }
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(now) { if (!several && field.text != now) field = TextFieldValue(now, TextRange(now.length)) }
    fun put(v: TextFieldValue) { val was = field.text; field = v; if (!several && v.text != was) ed.setText(i, v.text) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BasicTextField(
            field, ::put,
            Modifier.fillMaxWidth().heightIn(min = 76.dp, max = 168.dp).onFocusChanged { on = it.isFocused }.semantics { contentDescription = "نص الوسوم" },
            textStyle = fieldStyle(TextStyle(color = ink, fontSize = 14.5.sp, fontFamily = MaterialTheme.typography.bodyLarge.fontFamily, textDirection = TextDirection.Ltr)),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
            visualTransformation = remember(scheme.primary, scheme.tertiary, ink) { TagInk(scheme.primary, scheme.tertiary, ink.copy(alpha = 0.5f)) },
            cursorBrush = SolidColor(scheme.primary),
            decorationBox = { inner ->
                Box(Modifier.drawBehind {
                    drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(15.dp.toPx()))
                    if (on) drawRoundRect(scheme.primary, cornerRadius = CornerRadius(15.dp.toPx()), style = Stroke(1.6.dp.toPx()))
                }.padding(horizontal = 13.dp, vertical = 10.dp)) { inner() }
            }
        )
        // the signs of the format, which most keyboards keep two pages away
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for ((sign, back) in SIGNS) Box(
                Modifier.widthIn(min = 40.dp).height(34.dp).tapped("إدراج $sign", 11.dp, restLight = 0.055f) {
                    val a = field.selection.min; val b = field.selection.max
                    // (between a pair of them, what is chosen, or the cursor)
                    val inside = if (back > 0) field.text.substring(a, b) else ""
                    val put = sign.dropLast(back) + inside + sign.takeLast(back)
                    put(TextFieldValue(field.text.replaceRange(a, b, put), TextRange(a + put.length - if (inside.isEmpty()) back else 0)))
                }.padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) { Text(sign, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
        }
    }
    if (several) {
        val tags = TagLine.parse(field.text)
        ToolNote("تُضاف هذه الوسوم إلى بداية كل سطر من الأسطر المحددة.")
        LiquidButton(onClick = { ed.retag(hands.lines) { _, l, _ -> TagLine.parse(field.text + l.toString()) }; field = TextFieldValue("") }, enabled = tags.hasTags && tags.plain.isEmpty(), material = GlassMaterial.Tinted, minHeight = 42.dp, modifier = Modifier.fillMaxWidth()) { Label("إضافة إلى ${Words.ofLines(hands.lines.size)}") }
    }
}
/** What is put in at a touch, and how many of its signs come after the cursor. */
private val SIGNS = listOf("{\\}" to 1, "\\" to 0, "()" to 1, "," to 0, "&H&" to 1, "\\N" to 0, "\\h" to 0)
