package com.chimezie.tidy.clean

import android.content.Context

class KeptApps(context: Context) : Keep {
    private val box = context.getSharedPreferences("clean", Context.MODE_PRIVATE)
    override var kept: Set<String>
        get() = box.getStringSet("kept", null)?.toSet().orEmpty()
        set(v) = box.edit().putStringSet("kept", v).apply()
}
