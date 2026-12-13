package de.drvlabs.contactgrouper.groups

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat
import de.drvlabs.contactgrouper.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun rememberRingtonePicker(current: Uri?, onSelected: (Uri?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        val extra = RingtoneManager.EXTRA_RINGTONE_PICKED_URI
        // A null selection is valid, but an absent result must leave the current tone alone.
        if (result.resultCode == Activity.RESULT_OK && data != null && data.hasExtra(extra)) {
            onSelected(IntentCompat.getParcelableExtra(data, extra, Uri::class.java))
        }
    }
    return {
        try {
            launcher.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
            })
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.ringtone_picker_unavailable, Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
internal fun ringtoneTitle(uri: Uri): String {
    if (uri == android.provider.Settings.System.DEFAULT_RINGTONE_URI) {
        return stringResource(R.string.default_phone_tone)
    }
    return key(uri) {
        val context = LocalContext.current
        val fallback = stringResource(R.string.ringtone_unavailable)
        val title by produceState<String?>(null, context) {
            value = withContext(Dispatchers.IO) {
                try {
                    RingtoneManager.getRingtone(context, uri)?.getTitle(context) ?: fallback
                } catch (e: CancellationException) {
                    throw e
                } catch (_: RuntimeException) {
                    fallback
                }
            }
        }
        title ?: stringResource(R.string.group_ringtone)
    }
}
