package com.example.myhealth.health

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.MyHealthButton

/** Presentation only; permissions, sync jobs and upload consent remain in the Activity. */
data class HealthConnectUiState(
    val status: String = "",
    val backgroundStatus: String = "",
    val heartUploadStatus: String = "",
    val activityUploadStatus: String = "",
    val busy: Boolean = false,
    val refreshEnabled: Boolean = false,
    val disconnectEnabled: Boolean = false,
    val showBackground: Boolean = false,
    val heartUploadEnabled: Boolean = false,
    val activityUploadEnabled: Boolean = false,
    val heartUploadOn: Boolean = false,
    val activityUploadOn: Boolean = false,
)

object HealthConnectTags {
    const val CONTENT = "healthConnectContent"
    const val STATUS = "healthConnectStatus"
    const val PROGRESS = "healthConnectProgress"
    const val CONNECT = "healthConnectPermissions"
    const val REFRESH = "healthConnectRefresh"
    const val BACKGROUND = "healthConnectBackground"
    const val HEART = "healthConnectHeartUpload"
    const val ACTIVITY = "healthConnectActivityUpload"
    const val SETTINGS = "healthConnectSettings"
    const val PRIVACY = "healthConnectPrivacy"
    const val DISCONNECT = "healthConnectDisconnect"
    const val PRIVACY_CONTENT = "healthPrivacyContent"
    const val PRIVACY_BODY = "healthPrivacyBody"
}

/** Same vertical order, resource styles and margins as activity_health_connect.xml. */
@Composable
fun HealthConnectScreen(
    state: HealthConnectUiState,
    onConnect: () -> Unit,
    onRefresh: () -> Unit,
    onBackground: () -> Unit,
    onSettings: () -> Unit,
    onPrivacy: () -> Unit,
    onHeartUpload: () -> Unit,
    onActivityUpload: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).testTag(HealthConnectTags.CONTENT)
        .padding(dimensionResource(R.dimen.screen_padding))) {
        Text(stringResource(R.string.hc_provider_title), Modifier.fillMaxWidth().padding(bottom = 12.dp),
            style = MaterialTheme.typography.titleMedium)
        Text(state.status, Modifier.fillMaxWidth().testTag(HealthConnectTags.STATUS)
            .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyLarge)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).testTag(HealthConnectTags.PROGRESS),
            strokeCap = StrokeCap.Butt, gapSize = 0.dp)
        HealthButton(R.string.hc_connect, HealthConnectTags.CONNECT, onConnect, outlined = false)
        HealthButton(R.string.hc_sync, HealthConnectTags.REFRESH, onRefresh, enabled = state.refreshEnabled)
        SupportingStatus(state.backgroundStatus, Modifier.padding(bottom = 16.dp), live = false)
        if (state.showBackground) HealthButton(R.string.hc_background, HealthConnectTags.BACKGROUND, onBackground)
        SupportingStatus(state.heartUploadStatus, Modifier.padding(top = 16.dp))
        HealthButton(if (state.heartUploadOn) R.string.hc_upload_disable else R.string.hc_upload_enable,
            HealthConnectTags.HEART, onHeartUpload, enabled = state.heartUploadEnabled, top = 4.dp)
        SupportingStatus(state.activityUploadStatus, Modifier.padding(top = 16.dp))
        HealthButton(if (state.activityUploadOn) R.string.activity_upload_disable else R.string.activity_upload_enable,
            HealthConnectTags.ACTIVITY, onActivityUpload, enabled = state.activityUploadEnabled, top = 4.dp)
        HealthButton(R.string.hc_settings, HealthConnectTags.SETTINGS, onSettings, top = 16.dp)
        HealthButton(R.string.hc_privacy, HealthConnectTags.PRIVACY, onPrivacy)
        HealthButton(R.string.hc_disconnect, HealthConnectTags.DISCONNECT, onDisconnect, enabled = state.disconnectEnabled)
    }
}

@Composable
private fun SupportingStatus(value: String, modifier: Modifier, live: Boolean = true) {
    Text(value, modifier.fillMaxWidth().semantics { if (live) liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HealthButton(label: Int, tag: String, onClick: () -> Unit, enabled: Boolean = true,
    outlined: Boolean = true, top: Dp = 8.dp) {
    MyHealthButton(onClick, Modifier.fillMaxWidth().testTag(tag), enabled, outlined, top,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

/** The former ScrollView/TextView, with the same 24 dp padding and full body text. */
@Composable
fun HealthPrivacyScreen() {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).testTag(HealthConnectTags.PRIVACY_CONTENT).padding(24.dp)) {
        Text(stringResource(R.string.hc_privacy_body), Modifier.fillMaxWidth().testTag(HealthConnectTags.PRIVACY_BODY),
            style = MaterialTheme.typography.bodyLarge)
    }
}
