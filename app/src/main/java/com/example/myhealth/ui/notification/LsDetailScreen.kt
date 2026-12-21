package com.example.myhealth.ui.notification

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.*
import androidx.compose.ui.unit.dp
import com.example.myhealth.R
import com.example.myhealth.ui.compose.myHealthFieldColors

object LsDetailTags {
    const val CONTENT="medicineDetail"
    const val NAME="medicineDetailName"
    const val DESCRIPTION="medicineDetailDescription"
}

/** Same card_ls content as before, with its save/progress/status controls absent. */
@Composable
fun LsDetailScreen(name:String,description:String) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
        .verticalScroll(rememberScrollState()).testTag(LsDetailTags.CONTENT).padding(horizontal=dimensionResource(R.dimen.screen_padding))
        .padding(top=dimensionResource(R.dimen.screen_padding),bottom=32.dp)) {
        Text(name.ifEmpty {stringResource(R.string.naming)},Modifier.fillMaxWidth().padding(top=16.dp,bottom=12.dp).testTag(LsDetailTags.NAME),style=MaterialTheme.typography.titleMedium, color=if(name.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current)
        OutlinedTextField(description,{},readOnly=true,minLines=3,
            modifier=Modifier.fillMaxWidth().padding(top=4.dp,bottom=12.dp).testTag(LsDetailTags.DESCRIPTION).focusProperties {canFocus=false},
            label={Text(stringResource(R.string.ui_description))},shape=MaterialTheme.shapes.small,
            colors=myHealthFieldColors().copy(unfocusedIndicatorColor=colorResource(com.google.android.material.R.color.mtrl_outlined_stroke_color)))
    }
}
