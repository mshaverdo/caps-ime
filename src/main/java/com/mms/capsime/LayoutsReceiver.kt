package com.mms.capsime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Системе нужны только метаданные из манифеста, сам ресивер не вызывается.
class LayoutsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {}
}
