package com.readerh.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import com.readerh.app.data.LibraryRepository
import com.readerh.app.data.ReaderDatabase
import com.readerh.app.data.ReaderSettings
import com.readerh.app.security.PrivateAccess
import java.io.File

/** Tests exercise the real activities and codecs with their own files, database, PIN, and keys. */
class ReaderTestApplication : ReaderApplication() {
    override fun getFilesDir(): File = File(super.getFilesDir(), "instrumentation").apply { mkdirs() }
    override fun getCacheDir(): File = File(super.getCacheDir(), "instrumentation").apply { mkdirs() }
    override val database by lazy { ReaderDatabase.create(this, "instrumentation_reader.db") }
    override val repository by lazy { LibraryRepository(this, database.libraryDao()) }
    override val settings by lazy { ReaderSettings(this, "instrumentation_settings") }
    override val privateAccess by lazy { PrivateAccess(this, "instrumentation_private_access", "reader.instrumentation") }
}

class ReaderTestRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(javaClass.classLoader!!, ReaderTestApplication::class.java.name, context)
}
