package com.primebox.app.features.settings

import androidx.compose.foundation.lazy.LazyListScope
import com.primebox.app.features.addons.AddonListRow
import com.primebox.app.features.addons.addonsPageContent

internal fun LazyListScope.addonsSettingsContent(rows: List<AddonListRow>) {
    addonsPageContent(rows)
}
