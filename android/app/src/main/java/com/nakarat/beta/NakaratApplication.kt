package com.nakarat.beta

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

class NakaratApplication : Application(), DefaultLifecycleObserver {
    override fun onCreate() {
        super<Application>.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStop(owner: LifecycleOwner) {
        foregroundListener?.invoke(false)
    }

    override fun onStart(owner: LifecycleOwner) {
        foregroundListener?.invoke(true)
    }

    companion object {
        var foregroundListener: ((Boolean) -> Unit)? = null
    }
}
