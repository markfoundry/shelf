package com.markfoundry.shelf

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/** The "Other" and "All apps" assignment screen. Placeholder until Run C (M5). */
class AssignActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "Categories: coming in a later build." })
    }
}
