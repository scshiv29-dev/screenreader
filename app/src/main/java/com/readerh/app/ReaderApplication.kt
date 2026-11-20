package com.readerh.app

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.readerh.app.data.LibraryRepository
import com.readerh.app.data.ReaderDatabase
import com.readerh.app.data.ReaderSettings
import com.readerh.app.security.PrivateAccess

open class ReaderApplication : Application() {
    open val database by lazy { ReaderDatabase.create(this) }
    open val repository by lazy { LibraryRepository(this, database.libraryDao()) }
    open val settings by lazy { ReaderSettings(this) }
    open val privateAccess by lazy { PrivateAccess(this) }

    override fun onCreate() {
        super.onCreate()
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) { privateAccess.lock() }
        })
    }
}
