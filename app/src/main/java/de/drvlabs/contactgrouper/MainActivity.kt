package de.drvlabs.contactgrouper

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import de.drvlabs.contactgrouper.groups.MembershipEdit
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navigation
import de.drvlabs.contactgrouper.contacts.ContactDetailScreen
import de.drvlabs.contactgrouper.contacts.ContactsMainScreen
import de.drvlabs.contactgrouper.contacts.ContactsViewModel
import de.drvlabs.contactgrouper.groups.AddGroupScreen
import de.drvlabs.contactgrouper.groups.AddGroupViewModel
import de.drvlabs.contactgrouper.groups.DeviceSyncRingtoneConfirmationDialog
import de.drvlabs.contactgrouper.groups.GroupDetailScreen
import de.drvlabs.contactgrouper.groups.GroupViewModel
import de.drvlabs.contactgrouper.groups.GroupViewModel.Companion.factory as groupFactory
import de.drvlabs.contactgrouper.groups.GroupsMainScreen
import de.drvlabs.contactgrouper.groups.userMessageResId
import de.drvlabs.contactgrouper.permission.ContactsPermissionEvaluator
import de.drvlabs.contactgrouper.settings.SettingsRoute
import de.drvlabs.contactgrouper.settings.SettingsViewModel
import de.drvlabs.contactgrouper.ui.theme.AppTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        internal var bootstrapOverride: ((MainActivity, AppErrorReporter) -> MainActivityBootstrap)? =
            null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val appErrorReporter = AppErrorReporter(
            logSink = AppErrorFileLogStore(applicationContext)
        )
        val bootstrap = runCatching {
            val bootstrapper = bootstrapOverride ?: { activity: MainActivity, reporter: AppErrorReporter ->
                activity.bootstrapApp(reporter)
            }
            bootstrapper(this, appErrorReporter)
        }.getOrElse { throwable ->
            appErrorReporter.report(
                AppError.startupFatal(
                    origin = AppErrorOrigin.Bootstrap,
                    title = getString(R.string.app_error_start_failed_title),
                    userMessage = getString(R.string.app_error_startup_message),
                    throwable = throwable,
                    heading = getString(R.string.app_error_bootstrap_heading)
                )
            )
            null
        }

        setContent {
            AppTheme {
                val reporter = bootstrap?.appContainer?.appErrorReporter ?: appErrorReporter
                val currentError by reporter.currentError.collectAsState()

                if (bootstrap == null) {
                    Box(modifier = Modifier.fillMaxSize())
                } else {
                    MainActivityContent(
                        activity = this,
                        bootstrap = bootstrap,
                        currentError = currentError
                    )
                }

                currentError?.let { error ->
                    AppErrorDialog(
                        error = error,
                        onDismiss = reporter::clearCurrent,
                        onCloseApp = ::finishAffinity
                    )
                }
            }
        }
    }

    internal fun bootstrapApp(appErrorReporter: AppErrorReporter): MainActivityBootstrap {
        // The sync manager must share the retained screen models' repository after rotation.
        val appContainer = ViewModelProvider(this, viewModelFactory {
            initializer { AppDependencies(AppContainer(applicationContext, appErrorReporter)) }
        })[AppDependencies::class.java].container
        val contactsViewModel = ViewModelProvider(
            this,
            ContactsViewModel.factory(
                contactsDataSource = appContainer.contactsDataSource,
                repository = appContainer.groupsRepository
            )
        )[ContactsViewModel::class.java]
        val groupViewModel = ViewModelProvider(
            this,
            groupFactory(appContainer.groupsRepository)
        )[GroupViewModel::class.java]
        val settingsViewModel = ViewModelProvider(
            this,
            SettingsViewModel.factory(appContainer.appSettingsRepository)
        )[SettingsViewModel::class.java]

        return MainActivityBootstrap(
            appContainer = appContainer,
            contactsViewModel = contactsViewModel,
            groupViewModel = groupViewModel,
            settingsViewModel = settingsViewModel
        )
    }
}

private class AppDependencies(val container: AppContainer) : ViewModel()

internal data class MainActivityBootstrap(
    val appContainer: AppContainer,
    val contactsViewModel: ContactsViewModel,
    val groupViewModel: GroupViewModel,
    val settingsViewModel: SettingsViewModel
)

@Composable
private fun MainActivityContent(
    activity: MainActivity,
    bootstrap: MainActivityBootstrap,
    currentError: AppError?
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var hasRequestedPermission by rememberSaveable { mutableStateOf(false) }
    var permissionState by remember {
        mutableStateOf(
            ContactsPermissionEvaluator.evaluate(
                activity = activity,
                hasRequestedPermission = false
            )
        )
    }

    fun refreshPermissionState() {
        permissionState = ContactsPermissionEvaluator.evaluate(
            activity = activity,
            hasRequestedPermission = hasRequestedPermission
        )
    }

    DisposableEffect(hasRequestedPermission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissionState()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = {
            hasRequestedPermission = true
            refreshPermissionState()
        }
    )

    val navController = rememberNavController()
    val resources = LocalResources.current
    suspend fun showMessage(messageId: Int) {
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(resources.getString(messageId))
    }
    val coroutineScope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val bottomBarRoutes = navbarItems.map { it.route }

    if (permissionState.hasPermission) {
        val contactsViewModel = bootstrap.contactsViewModel
        val groupViewModel = bootstrap.groupViewModel
        val settingsViewModel = bootstrap.settingsViewModel
        val appContainer = bootstrap.appContainer
        val contactState by contactsViewModel.state.collectAsState()
        val groupState by groupViewModel.state.collectAsState()
        val pendingDeviceSyncRingtoneConfirmation by
            groupViewModel.pendingDeviceSyncRingtoneConfirmation.collectAsState()
        val appSettings by settingsViewModel.settings.collectAsState()

        LaunchedEffect(groupViewModel) {
            groupViewModel.messages.collect { messageResId ->
                showMessage(messageResId)
            }
        }

        LaunchedEffect(groupViewModel) {
            groupViewModel.undoRequests.collectLatest { delta ->
                val result = snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.members_updated),
                    actionLabel = resources.getString(R.string.undo),
                    withDismissAction = true,
                    duration = SnackbarDuration.Indefinite
                )
                if (result == SnackbarResult.ActionPerformed) groupViewModel.undo(delta)
            }
        }

        DisposableEffect(permissionState.hasPermission) {
            appContainer.deviceGroupSyncManager.start {
                coroutineScope.launch { showMessage(R.string.mutation_sync_ringtones_failed) }
            }
            onDispose {
                appContainer.deviceGroupSyncManager.stop()
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (currentRoute in bottomBarRoutes) {
                    BottomNavigation(navController = navController)
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = "contacts_graph",
                modifier = Modifier.padding(innerPadding),
                enterTransition = { fadeIn(animationSpec = tween(400)) },
                exitTransition = { fadeOut(animationSpec = tween(400)) }
            ) {
                navigation(
                    startDestination = Screen.NavBarScreen.Contacts.route,
                    route = "contacts_graph"
                ) {
                    composable(Screen.NavBarScreen.Contacts.route) {
                        ContactsMainScreen(
                            navController = navController,
                            state = contactState,
                            groups = groupState.groups,
                            onCreateContact = {
                                activity.openContactInsert(appContainer.appErrorReporter)
                            },
                            onSetContactsGroups = groupViewModel::changeMemberships,
                            hasSeenMultipleGroupsRingtoneInfo =
                            appSettings.hasSeenMultipleGroupsRingtoneInfo,
                            onMultipleGroupsRingtoneInfoAcknowledged =
                            settingsViewModel::acknowledgeMultipleGroupsRingtoneInfo
                        )
                    }
                    composable(
                        route = Screen.ContactDetails.route,
                        arguments = listOf(
                            navArgument(Screen.ContactDetails.ARG_CONTACT_ID) {
                                type = NavType.LongType
                            }
                        ),
                        enterTransition = {
                            slideInHorizontally(
                                initialOffsetX = { 1000 },
                                animationSpec = tween(300)
                            )
                        },
                        exitTransition = {
                            slideOutHorizontally(
                                targetOffsetX = { 1000 },
                                animationSpec = tween(300)
                            )
                        }
                    ) { backStackEntry ->
                        val contactId = backStackEntry.arguments?.getLong(
                            Screen.ContactDetails.ARG_CONTACT_ID
                        ) ?: return@composable

                        ContactDetailScreen(
                            navController = navController,
                            contactId = contactId,
                            contactState = contactState,
                            groupState = groupState,
                            onSaveGroups = { groupIds ->
                                groupViewModel.setContactGroups(contactId, groupIds)
                            },
                            onRemoveGroup = { groupId ->
                                groupViewModel.removeContactFromGroup(groupId, contactId)
                            },
                            onEditContact = { id ->
                                activity.openContactEdit(
                                    contactId = id,
                                    appErrorReporter = appContainer.appErrorReporter
                                )
                            },
                            onDeleteContact = { id ->
                                contactsViewModel.deleteContact(id).also { deleted ->
                                    if (!deleted) {
                                        showMessage(R.string.contact_delete_error)
                                    }
                                }
                            },
                            hasSeenMultipleGroupsRingtoneInfo =
                            appSettings.hasSeenMultipleGroupsRingtoneInfo,
                            onMultipleGroupsRingtoneInfoAcknowledged =
                            settingsViewModel::acknowledgeMultipleGroupsRingtoneInfo
                        )
                    }
                }

                navigation(
                    startDestination = Screen.NavBarScreen.Groups.route,
                    route = "groups_graph"
                ) {
                    composable(Screen.NavBarScreen.Groups.route) {
                        GroupsMainScreen(
                            navController = navController,
                            contactState = contactState,
                            groupState = groupState,
                            onRefresh = {
                                appContainer.deviceGroupSyncManager.syncNow()
                                    .userMessageResId()
                                    ?.let { showMessage(it) }
                            },
                            onDeleteGroups = { groupIds ->
                                groupViewModel.deleteGroups(groupIds)
                            }
                        )
                    }
                    composable(
                        route = Screen.AddGroup.route,
                        enterTransition = {
                            slideInHorizontally(
                                initialOffsetX = { 1000 },
                                animationSpec = tween(300)
                            )
                        },
                        exitTransition = {
                            slideOutHorizontally(
                                targetOffsetX = { 1000 },
                                animationSpec = tween(300)
                            )
                        }
                    ) {
                        val addGroupViewModel: AddGroupViewModel = viewModel(
                            factory = AddGroupViewModel.factory(appContainer.groupsRepository)
                        )
                        val addGroupState by addGroupViewModel.state.collectAsState()

                        LaunchedEffect(addGroupViewModel) {
                            addGroupViewModel.messages.collect { messageResId ->
                                showMessage(messageResId)
                            }
                        }

                        AddGroupScreen(
                            navController = navController,
                            state = addGroupState,
                            groups = groupState.groups,
                            onColorChange = addGroupViewModel::setColor,
                            onNameChange = addGroupViewModel::setGroupName,
                            onRingtoneSelected = addGroupViewModel::setRingtoneUri,
                            onCancel = {
                                addGroupViewModel.resetDraft()
                                navController.popBackStack()
                            },
                            onSave = { addGroupViewModel.saveGroup() }
                        )
                    }
                    composable(
                        route = Screen.GroupDetails.route,
                        arguments = listOf(
                            navArgument(Screen.GroupDetails.ARG_GROUP_ID) {
                                type = NavType.IntType
                            }
                        ),
                        enterTransition = {
                            slideInHorizontally(
                                initialOffsetX = { 1000 },
                                animationSpec = tween(300)
                            )
                        },
                        exitTransition = {
                            slideOutHorizontally(
                                targetOffsetX = { 1000 },
                                animationSpec = tween(300)
                            )
                        }
                    ) { backStackEntry ->
                        val groupId = backStackEntry.arguments?.getInt(
                            Screen.GroupDetails.ARG_GROUP_ID
                        ) ?: return@composable

                        GroupDetailScreen(
                            navController = navController,
                            groupId = groupId,
                            contactState = contactState,
                            groupState = groupState,
                            onEdit = { name, color -> groupViewModel.editGroup(groupId, name, color) },
                            onAddMembers = { ids ->
                                groupViewModel.changeMemberships(MembershipEdit.Bulk(ids, mapOf(groupId to true)))
                            },
                            onChangeRingtone = { ringtoneUri ->
                                groupViewModel.changeGroupRingtone(groupId, ringtoneUri)
                            },
                            onDeleteGroup = {
                                groupViewModel.deleteGroup(groupId)
                            }
                        )
                    }
                }

                navigation(
                    startDestination = Screen.NavBarScreen.Settings.route,
                    route = "settings_graph"
                ) {
                    composable(Screen.NavBarScreen.Settings.route) {
                        SettingsRoute(viewModel = settingsViewModel)
                    }
                }
            }
        }

        pendingDeviceSyncRingtoneConfirmation?.let { confirmation ->
            DeviceSyncRingtoneConfirmationDialog(
                confirmation = confirmation,
                onCancel = { groupViewModel.cancelPendingDeviceSyncRingtoneChanges(confirmation) },
                onAccept = {
                    coroutineScope.launch {
                        groupViewModel.acceptPendingDeviceSyncRingtoneChanges(confirmation)
                    }
                }
            )
        }
    } else {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }

    if (!permissionState.hasPermission && currentError?.kind != AppErrorKind.StartupFatal) {
        PermissionDialog(
            permanentlyDenied = permissionState.permanentlyDenied,
            onRequestPermission = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.WRITE_CONTACTS
                    )
                )
            }
        )
    }
}

@Composable
fun PermissionDialog(
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    val dialogText: String
    val buttonText: String
    val onButtonClick: () -> Unit

    if (permanentlyDenied) {
        dialogText = stringResource(R.string.permission_permanently_denied_message)
        buttonText = stringResource(R.string.action_open_settings)
        onButtonClick = { context.openAppSettings() }
    } else {
        dialogText = stringResource(R.string.permission_request_message)
        buttonText = stringResource(R.string.action_grant_permissions)
        onButtonClick = onRequestPermission
    }

    AlertDialog(
        onDismissRequest = { },
        title = { Text(stringResource(R.string.permission_required_title)) },
        text = { Text(dialogText) },
        confirmButton = {
            TextButton(onClick = onButtonClick) {
                Text(buttonText)
            }
        }
    )
}

fun Context.openAppSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null)
    )
    startActivity(intent)
}

fun Context.openContactInsert(appErrorReporter: AppErrorReporter) {
    runCatching {
        startActivity(
            Intent(Intent.ACTION_INSERT).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                putExtra("finishActivityOnSaveCompleted", true)
            }
        )
    }.onFailure { throwable ->
        appErrorReporter.reportContactIntentFailure(
            title = "Create Contact Failed",
            userMessage = "The app could not open the contact creator.",
            throwable = throwable
        )
    }
}

fun Context.openContactEdit(contactId: Long, appErrorReporter: AppErrorReporter) {
    runCatching {
        val contactUri = ContentUris.withAppendedId(
            ContactsContract.Contacts.CONTENT_URI,
            contactId
        )
        startActivity(
            Intent(Intent.ACTION_EDIT).apply {
                setDataAndType(contactUri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
                putExtra("finishActivityOnSaveCompleted", true)
            }
        )
    }.onFailure { throwable ->
        appErrorReporter.reportContactIntentFailure(
            title = "Edit Contact Failed",
            userMessage = "The app could not open the contact editor.",
            throwable = throwable
        )
    }
}

private fun AppErrorReporter.reportContactIntentFailure(
    title: String,
    userMessage: String,
    throwable: Throwable
) {
    report(
        AppError.runtimeUnexpected(
            origin = AppErrorOrigin.ContactsImport,
            title = title,
            userMessage = userMessage,
            throwable = throwable,
            heading = userMessage
        )
    )
}
