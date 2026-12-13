package de.drvlabs.contactgrouper.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.drvlabs.contactgrouper.R
import de.drvlabs.contactgrouper.ui.theme.readableContentColorFor
import de.drvlabs.contactgrouper.ui.theme.toHsl
import de.drvlabs.contactgrouper.ui.theme.vibrantGroupColor
import de.drvlabs.contactgrouper.ui.theme.visibleGroupColor

internal val defaultGroupColor = Color(0xFFA8C9FF)
private val palette = listOf(
    defaultGroupColor to R.string.sky,
    Color(0xFFCAB6FF) to R.string.lilac,
    Color(0xFFFFB4CA) to R.string.rose,
    Color(0xFFFFC499) to R.string.peach,
    Color(0xFFF9DF87) to R.string.honey,
    Color(0xFF91DEBF) to R.string.mint
)

@Composable
internal fun GroupColors(selected: Color, groups: List<Group>, choose: (Color) -> Unit) {
    var pickerTitle by rememberSaveable { mutableStateOf<Int?>(null) }
    val swatches = remember(groups, selected) {
        (palette.map { it.first } + groups.map { it.color } + selected)
            .distinctBy(::visibleGroupColor)
    }
    val selectedFill = visibleGroupColor(selected)
    Text(stringResource(R.string.group_color), style = MaterialTheme.typography.labelLarge)
    FlowRow(Modifier.selectableGroup()) {
        for (color in swatches) {
            val fill = visibleGroupColor(color)
            val checked = fill == selectedFill
            val label = palette.find { it.first == color }?.second
            val name = if (label != null) stringResource(label) else fill.hexLabel()
            Box(
                Modifier.size(48.dp).semantics { contentDescription = name }
                    .selectable(checked, role = Role.RadioButton) {
                        if (checked) pickerTitle = R.string.edit_color else choose(color)
                    }
                    .padding(5.dp).background(fill, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (checked) Icon(Icons.Default.Edit, stringResource(R.string.edit_color),
                    Modifier.size(18.dp), tint = readableContentColorFor(fill))
            }
        }
        IconButton(onClick = { pickerTitle = R.string.add_color }, modifier = Modifier.size(48.dp)) {
            Box(Modifier.size(38.dp).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, stringResource(R.string.add_color))
            }
        }
    }
    pickerTitle?.let { title ->
        GroupColorPicker(stringResource(title), selected, { pickerTitle = null }) { color ->
            val fill = visibleGroupColor(color)
            choose(swatches.firstOrNull { visibleGroupColor(it) == fill } ?: color)
            pickerTitle = null
        }
    }
}

private fun Color.hexLabel() = "#%06X".format(toArgb() and 0xFFFFFF)

@Composable
private fun GroupColorPicker(title: String, initial: Color, dismiss: () -> Unit, choose: (Color) -> Unit) {
    val (initialHue, saturation) = remember(initial) { visibleGroupColor(initial).toHsl() }
    val slider = rememberSliderState(initialHue, 0, 0f..360f)
    val color = if (slider.value == initialHue) initial else vibrantGroupColor(slider.value, saturation)
    val fill = visibleGroupColor(color)
    val spectrum = remember(saturation) {
        Brush.horizontalGradient((0..360 step 5).map { vibrantGroupColor(it.toFloat(), saturation) })
    }
    val hueLabel = stringResource(R.string.color_hue)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(64.dp).background(fill, MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center) {
                    Text(fill.hexLabel(), color = readableContentColorFor(fill))
                }
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    modifier = Modifier.semantics { contentDescription = hueLabel },
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.onSurface),
                    track = {
                        Spacer(Modifier.fillMaxWidth().height(24.dp).background(spectrum, CircleShape))
                    }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { choose(color) }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
