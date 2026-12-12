package de.drvlabs.contactgrouper

import android.graphics.Bitmap
import android.provider.Settings
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.drawToBitmap
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.drvlabs.contactgrouper.contacts.Contact
import de.drvlabs.contactgrouper.contacts.ContactsMainScreen
import de.drvlabs.contactgrouper.contacts.ContactsStateMapper
import de.drvlabs.contactgrouper.groups.Group
import de.drvlabs.contactgrouper.groups.GroupDetailScreen
import de.drvlabs.contactgrouper.groups.GroupMembership
import de.drvlabs.contactgrouper.groups.GroupsListState
import de.drvlabs.contactgrouper.groups.GroupsMainScreen
import de.drvlabs.contactgrouper.ui.theme.AppTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PlayScreenshots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "en-rUS-w390dp-h694dp-xxhdpi")
    fun englishPhone() = capture("en-US", "phone")

    @Test @Config(qualifiers = "de-rDE-w390dp-h694dp-xxhdpi")
    fun germanPhone() = capture("de-DE", "phone")

    @Test @Config(qualifiers = "en-rUS-sw648dp-w1152dp-h648dp-land-xhdpi")
    fun englishTablet() = capture("en-US", "tablet")

    @Test @Config(qualifiers = "de-rDE-sw648dp-w1152dp-h648dp-land-xhdpi")
    fun germanTablet() = capture("de-DE", "tablet")

    private enum class Scene { RINGTONE, GROUPS, SELECT, SEARCH }

    private fun capture(locale: String, device: String) {
        val names = when (locale) {
            "de-DE" -> listOf("Familie", "Freunde", "Wandern", "Orchester", "Arbeit", "Yoga")
            else -> listOf("Family", "Friends", "Hiking", "Orchestra", "Work", "Yoga")
        }
        val colors = listOf(0xFFABC7FF, 0xFFFFC7AE, 0xFFA8E0C8, 0xFFDFC3FA, 0xFFFFDF87, 0xFFFFBED8)
        val visibleNames = if (device == "phone") names.dropLast(1) else names
        val groups = GroupsListState(visibleNames.mapIndexed { i, name ->
            Group(i, name, Color(colors[i]), if (i in listOf(1, 4)) Settings.System.DEFAULT_RINGTONE_URI else null)
        }.sortedBy { it.name })
        val members = listOf(
            "Ada Keller" to listOf(1, 2), "Alex Weber" to listOf(0), "Amira Santos" to listOf(4, 1),
            "Ben Weber" to listOf(0, 2), "Clara Fischer" to listOf(3, 1), "David Park" to listOf(4, 5),
            "Elena Weber" to listOf(0), "Felix Chen" to listOf(1, 2), "Ida Novak" to listOf(3, 4),
            "Jonas Weber" to listOf(0, 3), "Lina Park" to listOf(4, 5), "Mika Bauer" to listOf(2),
            "Noah Weber" to listOf(0), "Sophie Weber" to listOf(0, 2), "Theo Klein" to listOf(4),
            "Uma Costa" to emptyList(), "Vera Martin" to emptyList(), "Yuki Sato" to emptyList()
        )
        val contacts = ContactsStateMapper.build(
            contacts = members.mapIndexed { i, (name, _) ->
                Contact(i.toLong(), name, null, null, customRingtone = null)
            },
            groups = groups.groups,
            memberships = members.flatMapIndexed { i, (_, ids) ->
                ids.filter { it in visibleNames.indices }.mapIndexed { rank, id ->
                    GroupMembership(id, i.toLong(), assignedAt = 100L - rank)
                }
            }
        )

        var scene by mutableStateOf(Scene.RINGTONE)
        compose.setContent {
            AppTheme(dynamicColor = false) {
                key(scene) {
                    val nav = rememberNavController()
                    if (scene == Scene.RINGTONE) {
                        GroupDetailScreen(
                            nav, 0, contacts, groups,
                            onEdit = { _, _ -> error("read only") },
                            onAddMembers = { error("read only") },
                            onChangeRingtone = { error("read only") },
                            onDeleteGroup = { error("read only") }
                        )
                    } else {
                        val tab = if (scene == Scene.GROUPS) Screen.NavBarScreen.Groups else Screen.NavBarScreen.Contacts
                        Scaffold(bottomBar = { BottomNavigation(nav) }) { padding ->
                            NavHost(nav, tab.route, Modifier.padding(padding)) {
                                composable(Screen.NavBarScreen.Groups.route) {
                                    GroupsMainScreen(nav, contacts, groups, {}, { error("read only") })
                                }
                                composable(Screen.NavBarScreen.Contacts.route) {
                                    ContactsMainScreen(nav, contacts, groups.groups, {}, { error("read only") })
                                }
                            }
                        }
                    }
                }
            }
        }
        for (next in Scene.entries) {
            compose.runOnIdle { scene = next }
            compose.waitForIdle()
            when (next) {
                Scene.SELECT -> {
                    compose.onNodeWithText("Ada Keller").performTouchInput { longClick() }
                    compose.onNodeWithText("Amira Santos").performClick()
                }
                Scene.SEARCH -> compose.onNodeWithText(compose.activity.getString(R.string.contacts_search_label))
                    .performTextInput(names[1])
                else -> Unit
            }
            val bitmap = compose.runOnIdle {
                compose.activity.findViewById<View>(android.R.id.content).drawToBitmap()
            }
            val file = File("build/play-captures/$locale/$device/${next.name.lowercase()}.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        }
    }
}
