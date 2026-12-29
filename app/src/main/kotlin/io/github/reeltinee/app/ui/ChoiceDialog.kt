package io.github.reeltinee.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Text

/**
 * Compact dialog panel on solid ink, sized to its content instead of stretching across the TV
 * screen, with Bricolage Display title and clean rounded buttons.
 */
@Composable
internal fun ChoiceDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val brand = LocalBrand.current
    val phone = LocalPhone.current
    val shape = RoundedCornerShape(20.dp)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(min = if (phone) 280.dp else 340.dp, max = if (phone) 360.dp else 540.dp)
                .wrapContentWidth()
                .background(brand.background, shape)
                .border(BorderStroke(1.dp, brand.surfaceRaised), shape)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                fontFamily = BricolageDisplay,
                fontWeight = FontWeight.Bold,
                fontSize = if (phone) 22.sp else 24.sp,
                letterSpacing = (-0.015).em,
                color = brand.text,
            )
            content()
        }
    }
}

/** Places 2–3 confirmation buttons in a single horizontal row when they fit, wrapping gracefully if needed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChoiceButtonRow(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
internal fun ChoiceButton(label: String, focus: FocusRequester? = null, onClick: () -> Unit) {
    val brand = LocalBrand.current
    val modifier = if (focus != null) Modifier.focusRequester(focus) else Modifier
    Button(
        onClick = onClick,
        modifier = modifier.tap(onClick),
        scale = ButtonDefaults.scale(focusedScale = 1f),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(if (LocalPhone.current) 14.dp else 9.dp)),
        colors = ButtonDefaults.colors(
            containerColor = brand.surfaceRaised,
            contentColor = brand.text,
            focusedContainerColor = brand.focus,
            focusedContentColor = brand.background,
        ),
    ) {
        Text(
            label,
            fontFamily = Bricolage,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (focus != null && !LocalPhone.current) {
        LaunchedEffect(focus) { focus.requestWhenReady() }
    }
}
