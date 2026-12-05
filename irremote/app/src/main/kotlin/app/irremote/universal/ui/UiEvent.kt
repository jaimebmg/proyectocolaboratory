package app.irremote.universal.ui

import androidx.annotation.StringRes

/** One-shot message shown as a snackbar. */
class UiEvent(@StringRes val messageRes: Int, val args: List<String> = emptyList())
