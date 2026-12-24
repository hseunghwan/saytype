package com.saytype.android.app.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

class Copy(@param:StringRes val text: Int, @param:StringRes vararg val labels: Int)

@Composable
fun Copy.string(): String = stringResource(text, *labels.map { stringResource(it) }.toTypedArray())
