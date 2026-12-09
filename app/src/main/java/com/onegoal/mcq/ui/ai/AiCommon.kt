package com.onegoal.mcq.ui.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onegoal.mcq.R
import com.onegoal.mcq.data.ai.AiError
import com.onegoal.mcq.data.ai.BalanceDto

/** Free questions and credits left, as two small pills. */
@Composable
fun BalancePills(balance: BalanceDto, modifier: Modifier = Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Pill(Icons.Filled.CardGiftcard, stringResource(R.string.ai_balance_free, balance.freeLeft), Color(0xFFE8F5E9), Color(0xFF2E7D32))
        Pill(Icons.Filled.Bolt, stringResource(R.string.ai_balance_credits, balance.creditsLeft), Color(0xFFFFF3E0), Color(0xFFEF6C00))
    }
}

@Composable
private fun Pill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, background: Color, content: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.padding(end = 4.dp))
        Text(text, color = content, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** User-facing text for an [AiError]. */
@Composable
fun aiErrorText(error: AiError): String {
    val context = LocalContext.current
    return when (error) {
        AiError.Network -> context.getString(R.string.ai_error_network)
        AiError.NeedsLogin -> context.getString(R.string.ai_session_expired)
        is AiError.NoCredits -> context.getString(R.string.ai_no_credits_message)
        is AiError.PurchasePending -> error.message ?: context.getString(R.string.credits_pending)
        is AiError.Message -> error.message ?: context.getString(R.string.ai_error_generic)
        AiError.ImageUnreadable -> context.getString(R.string.ai_image_unreadable)
        AiError.ImageTooLarge -> context.getString(R.string.ai_image_too_large)
    }
}
