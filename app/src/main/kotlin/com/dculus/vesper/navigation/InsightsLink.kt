package com.dculus.vesper.navigation

import android.content.Intent
import com.dculus.vesper.feature.insights.EXTRA_OPEN_INSIGHTS

/** Whether [intent] is a tap on the weekly summary notification. */
internal fun Intent?.asksForInsights(): Boolean = this?.getBooleanExtra(EXTRA_OPEN_INSIGHTS, false) == true
