package de.drvlabs.contactgrouper.groups

import android.net.Uri
import androidx.compose.ui.graphics.Color

data class AddGroupState(
    val color: Color = defaultGroupColor,
    val name: String = "",
    val ringtoneUri: Uri? = null
)
