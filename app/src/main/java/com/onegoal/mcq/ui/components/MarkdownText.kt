package com.onegoal.mcq.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val LinkColor = Color(0xFF1565C0)
private val CodeBackground = Color(0xFFF1F3F5)
private val QuoteBar = Color(0xFFCBD5E1)
private val MutedText = Color(0xFF4B5563)

/**
 * Draws Markdown (as written by the AI) with real bold, headings, lists, code and images instead of
 * the raw "**" and "#" characters. [onImageClick] opens an image larger.
 */
@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 15.sp,
    color: Color = Color(0xFF1F2937),
    onImageClick: ((String) -> Unit)? = null,
) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    val lineHeight = fontSize * 1.45f
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            val previous = blocks.getOrNull(index - 1)
            val top = when {
                index == 0 -> 0.dp
                block is MdBlock.ListItem && previous is MdBlock.ListItem -> 4.dp
                block is MdBlock.Heading -> 14.dp
                else -> 10.dp
            }
            val spaced = Modifier.padding(top = top)
            when (block) {
                is MdBlock.Heading -> Text(
                    block.text.toAnnotated(),
                    fontSize = when (block.level) {
                        1 -> fontSize * 1.35f
                        2 -> fontSize * 1.22f
                        else -> fontSize * 1.1f
                    },
                    fontWeight = FontWeight.Bold,
                    color = color,
                    modifier = spaced,
                )
                is MdBlock.Paragraph -> Text(
                    block.text.toAnnotated(),
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    color = color,
                    modifier = spaced,
                )
                is MdBlock.ListItem -> Row(spaced.padding(start = (4 + block.depth * 16).dp)) {
                    Text(
                        if (block.ordered) block.marker else if (block.depth > 0) "◦" else "•",
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = if (block.ordered) FontWeight.SemiBold else FontWeight.Normal,
                        color = color,
                        modifier = Modifier.widthIn(min = 22.dp).padding(end = 6.dp),
                    )
                    Text(
                        block.text.toAnnotated(),
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        color = color,
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Code -> Box(
                    spaced
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CodeBackground)
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(block.text, fontFamily = FontFamily.Monospace, fontSize = fontSize * 0.88f, color = color)
                }
                is MdBlock.Quote -> Row(spaced.height(IntrinsicSize.Min)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(QuoteBar))
                    Text(
                        block.text.toAnnotated(),
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontStyle = FontStyle.Italic,
                        color = MutedText,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
                is MdBlock.Image -> AsyncImage(
                    model = block.url,
                    contentDescription = block.alt.ifBlank { null },
                    contentScale = ContentScale.Fit,
                    modifier = spaced
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .then(if (onImageClick != null) Modifier.clickable { onImageClick(block.url) } else Modifier),
                )
                MdBlock.Rule -> HorizontalDivider(spaced.padding(vertical = 4.dp))
            }
        }
    }
}

private fun MdInline.toAnnotated(): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        when (span.style) {
            MdStyle.Bold -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), span.start, span.end)
            MdStyle.Italic -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), span.start, span.end)
            MdStyle.Strike -> addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), span.start, span.end)
            MdStyle.Code -> addStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = CodeBackground),
                span.start,
                span.end,
            )
            MdStyle.Link -> addLink(
                LinkAnnotation.Url(
                    span.url.orEmpty(),
                    TextLinkStyles(SpanStyle(color = LinkColor, textDecoration = TextDecoration.Underline)),
                ),
                span.start,
                span.end,
            )
        }
    }
}
