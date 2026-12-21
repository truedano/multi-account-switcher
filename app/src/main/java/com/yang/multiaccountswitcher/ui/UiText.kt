package com.yang.multiaccountswitcher.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

sealed interface UiText {
    data class Resource(
        @param:StringRes val resId: Int,
        val args: List<Any> = emptyList(),
    ) : UiText {
        constructor(@StringRes resId: Int, vararg args: Any) : this(resId, args.toList())
    }

    data class Dynamic(val value: String) : UiText

    fun asString(context: Context): String = when (this) {
        is Resource -> {
            if (args.isEmpty()) context.getString(resId)
            else context.getString(resId, *args.toTypedArray())
        }
        is Dynamic -> value
    }

    @Composable
    fun asString(): String = when (this) {
        is Resource -> {
            if (args.isEmpty()) stringResource(resId)
            else stringResource(resId, *args.toTypedArray())
        }
        is Dynamic -> value
    }
}
